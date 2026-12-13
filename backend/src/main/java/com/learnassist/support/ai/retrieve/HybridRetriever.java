package com.learnassist.support.ai.retrieve;

import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 混合检索：关键词 + 向量，用 RRF（倒数排名融合）合并。
 *
 * <p>为什么不直接按分数相加：两边的分数不在同一量纲
 * （ILIKE 命中数是 0~6 的整数，余弦相似度是 0~1 的小数），直接加会被一边主导。
 * RRF 只看排名不看分数，天然规避这个问题。
 *
 * <p>公式：score(d) = Σ 1 / (k + rank_i)，k 取 60（业界常用值）。
 *
 * <p>两路都要有结果才有融合的意义。向量那一路交给 {@link VectorRetriever}：
 * 它内部先试外部 EMBED 端点，不行就用 {@link LocalVectorRetriever} 的本地向量，
 * 所以"没配端点"不再等于"向量路是空的"。只有本地也算不出来时，
 * 才会退化成"只有关键词"的单路检索。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HybridRetriever implements Retriever {

    private static final int K = 60;

    private final KeywordRetriever keywordRetriever;
    private final VectorRetriever vectorRetriever;

    @Override
    public String name() {
        return "hybrid";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        List<RetrievalHit> keywordHits = keywordRetriever.retrieve(ctx, limit);
        List<RetrievalHit> vectorHits = vectorRetriever.retrieve(ctx, limit);

        if (vectorHits.isEmpty()) {
            // 向量那一路没结果（没配端点或没数据），直接用关键词的
            return keywordHits;
        }
        if (keywordHits.isEmpty()) {
            return vectorHits;
        }

        Map<Long, Double> scores = new LinkedHashMap<>();
        Map<Long, RetrievalHit> byId = new LinkedHashMap<>();

        accumulate(keywordHits, scores, byId);
        accumulate(vectorHits, scores, byId);

        List<RetrievalHit> merged = new ArrayList<>(byId.values());
        merged.sort((a, b) -> Double.compare(
                scores.getOrDefault(b.getChunkId(), 0.0),
                scores.getOrDefault(a.getChunkId(), 0.0)));

        List<RetrievalHit> out = merged.size() > limit ? merged.subList(0, limit) : merged;
        log.debug("混合检索：关键词 {} 条 + 向量 {} 条 → 合并 {} 条",
                keywordHits.size(), vectorHits.size(), out.size());
        return out;
    }

    private void accumulate(List<RetrievalHit> hits, Map<Long, Double> scores,
                            Map<Long, RetrievalHit> byId) {
        for (int i = 0; i < hits.size(); i++) {
            RetrievalHit h = hits.get(i);
            if (h.getChunkId() == null) {
                continue;
            }
            byId.putIfAbsent(h.getChunkId(), h);
            scores.merge(h.getChunkId(), 1.0 / (K + i + 1), Double::sum);
        }
    }
}
