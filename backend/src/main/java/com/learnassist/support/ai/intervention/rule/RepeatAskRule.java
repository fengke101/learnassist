package com.learnassist.support.ai.intervention.rule;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.intervention.InterventionRule;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 同一会话里反复问同一件事 → 降为提示。
 *
 * <p>判据是"最近几轮用户发言与本次提问的关键词重合度高"，
 * 不需要额外查询，用上下文里的历史就能算。
 */
@Component
@Order(20)
@RequiredArgsConstructor
public class RepeatAskRule implements InterventionRule {

    private static final int WINDOW = 4;
    private static final double THRESHOLD = 0.6;

    @Override
    public int order() {
        return 20;
    }

    @Override
    public Optional<HelpDecision> evaluate(PipelineContext ctx) {
        String current = ctx.getQuestion();
        if (current == null || ctx.getHistory().isEmpty()) {
            return Optional.empty();
        }

        var userTurns = ctx.getHistory().stream()
                .filter(t -> "USER".equals(t.getRole()))
                .skip(Math.max(0, ctx.getHistory().stream()
                        .filter(t -> "USER".equals(t.getRole())).count() - WINDOW))
                .toList();

        long repeated = userTurns.stream()
                .filter(t -> similarity(t.getContent(), current) >= THRESHOLD)
                .count();

        if (repeated >= 2) {
            return Optional.of(HelpDecision.of("L2", "REPEAT_ASK",
                    "这个问题你已经问了几次了，我先给方向，你顺着想想"));
        }
        return Optional.empty();
    }

    /** 用 2-gram 集合的 Jaccard 相似度，够用且不需要分词器 */
    static double similarity(String a, String b) {
        var sa = bigrams(a);
        var sb = bigrams(b);
        if (sa.isEmpty() || sb.isEmpty()) {
            return 0;
        }
        var inter = new java.util.HashSet<>(sa);
        inter.retainAll(sb);
        var union = new java.util.HashSet<>(sa);
        union.addAll(sb);
        return (double) inter.size() / union.size();
    }

    private static java.util.Set<String> bigrams(String s) {
        var set = new java.util.HashSet<String>();
        if (s == null) {
            return set;
        }
        String t = s.replaceAll("\\s+", "");
        for (int i = 0; i + 1 < t.length(); i++) {
            set.add(t.substring(i, i + 2));
        }
        return set;
    }
}
