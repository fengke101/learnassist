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

    /** app_config 里的键：local 哈希向量 / semantic 浏览器 MiniLM 向量 / cloud 外部 EMBED 端点 */
    public static final String MODE_KEY = "retrieval.embedding-mode";

    /** 浏览器端 MiniLM（384 维）写入 document_embedding 时用的 model_key（向量补零到 1536） */
    public static final String SEMANTIC_MODEL_KEY = "local-minilm-l6-v2";

    @Override
    public String name() {
        return "vector";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        // 处理方式是 per-user 的：每个用户可以在设置页各自选本地/语义/云端
        String mode = appConfigService.getString(MODE_KEY, ctx.getUserId());
        if ("local".equalsIgnoreCase(mode)) {
            return localRetriever.retrieve(ctx, limit);
        }
        if ("semantic".equalsIgnoreCase(mode)) {
            return semanticRetrieve(ctx, limit);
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

    /**
     * 本地语义检索：用浏览器端 MiniLM 算好的查询向量（384 维，补零到 1536）查向量表，
     * model_key 与浏览器写入的 chunk 向量一致。没带向量或查不到就落回本地哈希。
     */
    private List<RetrievalHit> semanticRetrieve(PipelineContext ctx, int limit) {
        float[] qv = ctx.getQueryVector();
        if (qv == null || qv.length == 0) {
            log.debug("semantic 模式但请求没带 queryVector，落回本地哈希");
            return localRetriever.retrieve(ctx, limit);
        }
        try {
            float[] padded = padToModelDim(qv);
            List<RetrievalHit> hits = chunkMapper.searchByVector(
                    ctx.getUserId(), LocalEmbeddingModel.toPgLiteral(padded), SEMANTIC_MODEL_KEY, limit);
            if (!hits.isEmpty()) {
                return hits;
            }
        } catch (Exception e) {
            log.warn("本地语义检索失败，落回本地哈希：{}", e.getMessage());
        }
        return localRetriever.retrieve(ctx, limit);
    }

    /** 384 维语义向量补零到向量列宽（余弦相似度下与 384 维等价） */
    private static float[] padToModelDim(float[] v) {
        if (v.length == LocalEmbeddingModel.DIM) {
            return v;
        }
        float[] out = new float[LocalEmbeddingModel.DIM];
        System.arraycopy(v, 0, out, 0, Math.min(v.length, out.length));
        return out;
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
