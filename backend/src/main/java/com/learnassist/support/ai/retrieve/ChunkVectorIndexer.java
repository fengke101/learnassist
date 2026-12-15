package com.learnassist.support.ai.retrieve;

import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.service.AppConfigService;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把知识块算成向量并落进 document_embedding。
 *
 * <p>两条路都覆盖：
 * <ul>
 *   <li><b>增量</b>——解析完成时调 {@link #indexDocument}，见
 *       {@code ChunkVectorIndexingAspect}；</li>
 *   <li><b>存量</b>——检索时调 {@link #ensureUserIndexed}，把之前解析过、
 *       但还没算向量的知识块补上（一上线就有数据可检索，不用用户重传文件）。</li>
 * </ul>
 *
 * <p>本地 {@link LocalEmbeddingModel} 每次都会写（兜底）。
 * 向量检索模式为 cloud 且用户配了 EMBED 端点时，另按外部模型写一份
 * （model_key 不同，两份向量互不混比）；没有外部端点时跳过。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChunkVectorIndexer {

    /** 一次 INSERT 的行数：太大容易顶到参数上限，太小往返次数多 */
    private static final int BATCH_SIZE = 100;

    /**
     * 单次检索最多补算多少块。
     *
     * <p>补算发生在问答主路径上，必须先给个上限：新用户第一次提问时库里可能
     * 攒了几千块，全量算完要几秒，宁可分几次补齐，也不要让第一条回答卡住。
     */
    private static final int BACKFILL_BUDGET = 500;

    /** 同一用户两次补算的间隔，避免连环提问时反复扫表 */
    private static final long BACKFILL_INTERVAL_MS = 10_000L;

    /** 单次文档索引最多调多少次外部 EMBED（每块一次请求，防止长文档一次解析打爆账单） */
    private static final int EXTERNAL_BATCH_LIMIT = 200;

    private final ChunkVectorMapper vectorMapper;
    private final DocumentMapper documentMapper;
    private final LocalEmbeddingModel localModel;
    private final AppConfigService appConfigService;
    private final EmbedEndpointResolver embedEndpointResolver;
    private final EmbeddingClient embeddingClient;

    private final Map<Long, Long> lastBackfillAt = new ConcurrentHashMap<>();

    /**
     * 给一份文档的全部知识块算本地向量（解析完成后调用）。
     *
     * <p>文档不是 READY 就直接返回：解析失败时块要么没写完要么被回滚，
     * 这时候算出来的向量没有意义。
     *
     * @return 实际写入的向量条数
     */
    public int indexDocument(Long documentId) {
        if (documentId == null) {
            return 0;
        }
        try {
            Document doc = documentMapper.selectById(documentId);
            if (doc == null || !"READY".equals(doc.getStatus())) {
                log.debug("document#{} 状态不是 READY，跳过向量索引", documentId);
                return 0;
            }
            List<DocumentChunk> chunks = vectorMapper.findDocumentChunks(documentId);
            if (chunks.isEmpty()) {
                return 0;
            }
            int written = writeVectors(chunks);
            log.info("document#{} 本地向量索引完成：{} 块 → 写入 {} 条",
                    documentId, chunks.size(), written);
            if ("cloud".equalsIgnoreCase(
                    appConfigService.getString(VectorRetriever.MODE_KEY, doc.getUserId()))) {
                written += writeExternalVectors(doc, chunks);
            }
            return written;
        } catch (Exception e) {
            // 索引失败不该影响解析结果——检索侧还有关键词兜底
            log.warn("document#{} 本地向量索引失败：{}", documentId, e.getMessage());
            return 0;
        }
    }

    /**
     * 补齐某用户缺向量的知识块（存量数据）。
     *
     * @return 本次实际写入的条数
     */
    public int ensureUserIndexed(Long userId) {
        if (userId == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        Long last = lastBackfillAt.get(userId);
        if (last != null && now - last < BACKFILL_INTERVAL_MS) {
            return 0;
        }
        lastBackfillAt.put(userId, now);

        try {
            long missing = vectorMapper.countMissing(userId, LocalEmbeddingModel.MODEL_KEY);
            if (missing <= 0) {
                return 0;
            }
            int budget = (int) Math.min(missing, BACKFILL_BUDGET);
            List<DocumentChunk> chunks = vectorMapper.findChunksMissingVector(
                    userId, LocalEmbeddingModel.MODEL_KEY, budget);
            int written = writeVectors(chunks);
            if (written > 0) {
                log.info("用户#{} 补算本地向量 {} 条（还差 {} 条）",
                        userId, written, Math.max(0, missing - written));
            }
            return written;
        } catch (Exception e) {
            log.warn("用户#{} 补算本地向量失败：{}", userId, e.getMessage());
            return 0;
        }
    }

    /** 按外部 EMBED 端点算一份向量。任何一步失败都放弃剩余块，不影响本地向量 */
    private int writeExternalVectors(Document doc, List<DocumentChunk> chunks) {
        ResolvedEndpoint endpoint = embedEndpointResolver.resolve(doc.getUserId());
        if (endpoint == null) {
            return 0;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        int tried = 0;
        for (DocumentChunk chunk : chunks) {
            if (tried >= EXTERNAL_BATCH_LIMIT) {
                log.info("document#{} 外部向量只写了前 {} 块，剩余留待下次", doc.getId(), tried);
                break;
            }
            tried++;
            try {
                float[] vec = embeddingClient.embed(chunk.getContent(), endpoint);
                if (vec == null || vec.length != LocalEmbeddingModel.DIM) {
                    log.warn("外部 EMBED 返回 {} 维，与向量列 {} 维不一致，放弃外部向量",
                            vec == null ? 0 : vec.length, LocalEmbeddingModel.DIM);
                    break;
                }
                Map<String, Object> row = new HashMap<>(2);
                row.put("chunkId", chunk.getId());
                row.put("vec", LocalEmbeddingModel.toPgLiteral(vec));
                rows.add(row);
                ids.add(chunk.getId());
            } catch (Exception e) {
                log.warn("外部向量化第 {} 块失败：{}", tried, e.getMessage());
                break;
            }
        }
        if (rows.isEmpty()) {
            return 0;
        }
        try {
            vectorMapper.deleteByChunkIds(ids, endpoint.modelKey());
            vectorMapper.insertBatch(rows, endpoint.modelKey(), LocalEmbeddingModel.DIM);
            log.info("document#{} 外部向量索引完成：{} 块（模型 {}）",
                    doc.getId(), rows.size(), endpoint.modelKey());
            return rows.size();
        } catch (Exception e) {
            log.warn("document#{} 外部向量写入失败：{}", doc.getId(), e.getMessage());
            return 0;
        }
    }

    /** 分批算 + 分批写 */
    private int writeVectors(List<DocumentChunk> chunks) {
        int written = 0;
        for (int from = 0; from < chunks.size(); from += BATCH_SIZE) {
            List<DocumentChunk> batch = chunks.subList(from,
                    Math.min(from + BATCH_SIZE, chunks.size()));

            List<Map<String, Object>> rows = new ArrayList<>(batch.size());
            List<Long> ids = new ArrayList<>(batch.size());

            for (DocumentChunk chunk : batch) {
                float[] vec = localModel.embed(chunk.getContent());
                if (LocalEmbeddingModel.isDegenerate(vec)) {
                    // 空块或纯标点，存进去只会污染排序
                    continue;
                }
                Map<String, Object> row = new HashMap<>(2);
                row.put("chunkId", chunk.getId());
                row.put("vec", LocalEmbeddingModel.toPgLiteral(vec));
                rows.add(row);
                ids.add(chunk.getId());
            }

            if (rows.isEmpty()) {
                continue;
            }
            vectorMapper.deleteByChunkIds(ids, LocalEmbeddingModel.MODEL_KEY);
            vectorMapper.insertBatch(rows, LocalEmbeddingModel.MODEL_KEY, LocalEmbeddingModel.DIM);
            written += rows.size();
        }
        return written;
    }
}