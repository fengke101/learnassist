package com.learnassist.support.ai.retrieve;

import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 本地向量检索——用 {@link LocalEmbeddingModel} 算出来的向量查 pgvector。
 *
 * <p>这是"没配 EMBED 端点"时的向量通道：不需要任何外部服务，
 * 装上就能用，让 vector / hybrid 两档不再依赖用户先去做配置。
 *
 * <p>查询侧只在两处与外部向量不同：算查询向量的函数、以及 model_key 的取值。
 * SQL 复用 {@link DocumentChunkMapper#searchByVector}——向量表和距离算子完全一样，
 * 分开写两套 SQL 只会让两边慢慢长歪。
 *
 * <p>它是 {@link VectorRetriever} 降级链的第二档：外部端点不可用或查不到时接手；
 * 这里再算不出来（空问题、纯标点），结果为空，由 {@link RetrieverRouter} 落到关键词。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LocalVectorRetriever implements Retriever {

    private final LocalEmbeddingModel localModel;
    private final ChunkVectorIndexer vectorIndexer;
    private final DocumentChunkMapper chunkMapper;

    @Override
    public String name() {
        return "vector:local";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        try {
            // 存量补算：老数据解析时还没有这一档，不补的话检索永远是空的
            vectorIndexer.ensureUserIndexed(ctx.getUserId());

            float[] vec = localModel.embed(ctx.getQuestion());
            if (LocalEmbeddingModel.isDegenerate(vec)) {
                log.debug("问题里没有可哈希的特征，本地向量检索跳过");
                return List.of();
            }

            List<RetrievalHit> hits = chunkMapper.searchByVector(
                    ctx.getUserId(),
                    LocalEmbeddingModel.toPgLiteral(vec),
                    LocalEmbeddingModel.MODEL_KEY,
                    limit);
            log.debug("本地向量检索命中 {} 条", hits.size());
            return hits;
        } catch (Exception e) {
            // 向量是增强项，失败交给关键词，别把整条回答拖垮
            log.warn("本地向量检索失败，交给关键词兜底：{}", e.getMessage());
            return List.of();
        }
    }
}
