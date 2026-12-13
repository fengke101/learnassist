package com.learnassist.support.ai.retrieve;

import com.learnassist.support.ai.PipelineContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 检索路由器。按配置选检索方式，**任何一档失败都退到关键词**。
 *
 * <p>为什么要路由器：向量检索是可选增强，不是前提。
 * 用户没配 EMBED 模型、模型欠费、库里没有向量——任何一条都只该降级，不该让回答失败。
 *
 * <p><b>向量通道的降级链</b>（实现在 {@link VectorRetriever}）：
 * 配了 EMBED 端点 → 外部嵌入模型；没配或调不通 → {@link LocalVectorRetriever}
 * 的纯本地哈希向量（不需要任何配置）；本地也算不出来 → 关键词。
 * 所以 {@code vector} / {@code hybrid} 两档开箱可用，不再要求用户先去设置页配端点。
 *
 * <p>配置：{@code learnassist.retrieval.mode}
 * <ul>
 *   <li>{@code keyword} —— 只用 ILIKE，零依赖</li>
 *   <li>{@code vector}  —— 只用向量，空结果时降级关键词</li>
 *   <li>{@code hybrid}（默认）—— RRF 融合关键词与向量两路</li>
 * </ul>
 *
 * <p>默认值取 hybrid 而不是 keyword：本地兜底让向量这一路永远有结果可给，
 * 没理由还默认把语义召回关掉。想彻底关掉向量就走 keyword。
 */
@Slf4j
@Component
@org.springframework.context.annotation.Primary
public class RetrieverRouter implements Retriever {

    private final KeywordRetriever keyword;
    private final VectorRetriever vector;
    private final HybridRetriever hybrid;
    private final String mode;

    public RetrieverRouter(KeywordRetriever keyword,
                           VectorRetriever vector,
                           HybridRetriever hybrid,
                           @Value("${learnassist.retrieval.mode:hybrid}") String mode) {
        this.keyword = keyword;
        this.vector = vector;
        this.hybrid = hybrid;
        this.mode = mode;
        log.info("检索模式 = {}（可选 keyword / vector / hybrid；向量按 外部端点 → 本地兜底 → 关键词 降级）",
                mode);
    }

    @Override
    public String name() {
        return "router:" + mode;
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        return switch (mode) {
            case "vector" -> {
                List<RetrievalHit> hits = vector.retrieve(ctx, limit);
                yield hits.isEmpty() ? keyword.retrieve(ctx, limit) : hits;
            }
            case "hybrid" -> hybrid.retrieve(ctx, limit);
            default -> keyword.retrieve(ctx, limit);
        };
    }
}
