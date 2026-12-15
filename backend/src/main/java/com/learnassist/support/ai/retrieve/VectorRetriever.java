package com.learnassist.support.ai.retrieve;

import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 向量检索入口。按"外部优先、本地兜底"选通道。
 *
 * <p>降级链（{@link RetrieverRouter} 从这里往下走）：
 * <ol>
 *   <li>用户配了 scope=EMBED 的端点 → 用外部嵌入模型；</li>
 *   <li>没配、调不通、或外部向量维度对不上库里的列 → {@link LocalVectorRetriever}
 *       用本地哈希向量；</li>
 *   <li>本地也算不出来（空问题、纯标点）→ 返回空，由路由落到关键词。</li>
 * </ol>
 *
 * <p>为什么外部那档还要校验维度：{@code document_embedding.embedding} 是
 * {@code vector(1536)}，而常见嵌入模型的维度并不一致
 * （text-embedding-3-large 3072、通义 v3 1024、GLM 2048）。
 * 维度不符时拿它去查 pgvector 会直接报错，而且根本不会命中任何已存向量，
 * 所以这里直接换本地通道，而不是把异常抛给上层。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VectorRetriever implements Retriever {

    private final DocumentChunkMapper chunkMapper;
    private final EmbedEndpointResolver embedEndpointResolver;
    private final EmbeddingClient embeddingClient;
    private final LocalVectorRetriever localRetriever;
    private final com.learnassist.service.AppConfigService appConfigService;

    /** app_config 里的键：local 强制走本地哈希向量，cloud 外部端点优先、本地兜底 */
    public static final String MODE_KEY = "retrieval.embedding-mode";

    @Override
    public String name() {
        return "vector";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        if ("local".equalsIgnoreCase(appConfigService.getString(MODE_KEY))) {
            return localRetriever.retrieve(ctx, limit);
        }
        ResolvedEndpoint embedEndpoint = embedEndpointResolver.resolve(ctx.getUserId());
        if (embedEndpoint != null) {
            List<RetrievalHit> hits = retrieveByEndpoint(ctx, embedEndpoint, limit);
            if (!hits.isEmpty()) {
                return hits;
            }
        }
        return localRetriever.retrieve(ctx, limit);
    }

    /** 走外部嵌入模型。任何一步不成立都返回空，让上层落到本地通道 */
    private List<RetrievalHit> retrieveByEndpoint(PipelineContext ctx,
                                                 ResolvedEndpoint endpoint, int limit) {
        try {
            float[] vec = embeddingClient.embed(ctx.getQuestion(), endpoint);
            if (vec == null || vec.length != LocalEmbeddingModel.DIM) {
                log.debug("EMBED 端点 {} 返回 {} 维，与向量列（{} 维）不一致，改用本地向量",
                        endpoint.modelKey(), vec == null ? 0 : vec.length, LocalEmbeddingModel.DIM);
                return List.of();
            }
            List<RetrievalHit> hits = chunkMapper.searchByVector(
                    ctx.getUserId(), LocalEmbeddingModel.toPgLiteral(vec),
                    endpoint.modelKey(), limit);
            log.debug("向量检索命中 {} 条（模型 {}）", hits.size(), endpoint.modelKey());
            return hits;
        } catch (Exception e) {
            // 向量检索是增强项，失败不该拖垮整条回答
            log.warn("外部向量检索失败，改用本地向量：{}", e.getMessage());
            return List.of();
        }
    }

}
