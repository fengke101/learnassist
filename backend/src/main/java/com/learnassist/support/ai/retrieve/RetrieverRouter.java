package com.learnassist.support.ai.retrieve;

import com.learnassist.support.ai.PipelineContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 检索路由器。按配置选择检索方式，**失败自动降级到关键词**。
 *
 * <p>为什么要路由器：向量检索是可选增强，不是前提。
 * 用户没配 EMBED 模型、模型欠费、库里没有向量——任何一条都只该降级，不该让回答失败。
 *
 * <p>配置：{@code learnassist.retrieval.mode}
 * <ul>
 *   <li>{@code keyword}（默认）—— 只用 ILIKE，零依赖</li>
 *   <li>{@code vector}  —— 只用向量，空结果时降级关键词</li>
 *   <li>{@code hybrid}  —— RRF 融合，向量那路空了就只剩关键词</li>
 * </ul>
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
                           @Value("${learnassist.retrieval.mode:keyword}") String mode) {
        this.keyword = keyword;
        this.vector = vector;
        this.hybrid = hybrid;
        this.mode = mode;
        log.info("检索模式 = {}（可选 keyword / vector / hybrid，向量不可用时自动降级）", mode);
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
