package com.learnassist.support.ai.retrieve;

import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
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
 * <p>只用本地 {@link LocalEmbeddingModel}，不调外部 API。
 * 外部 EMBED 端点的 chunk 向量需要批量请求 + 计费控制，不属于"本地兜底"这一档，
 * 检索侧仍会优先尝试外部端点（见 {@link VectorRetriever}）。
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

    private final ChunkVectorMapper vectorMapper;
    private final DocumentMapper documentMapper;
    private final LocalEmbeddingModel localModel;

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
