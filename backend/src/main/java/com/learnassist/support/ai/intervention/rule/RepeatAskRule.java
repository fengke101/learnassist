package com.learnassist.support.ai.intervention.rule;

import com.learnassist.support.ai.HelpDecision;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.intervention.InterventionRule;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 同一会话里反复问同一件事 → 降为提示。
 *
 * <p>判据是「最近几轮用户发言与本次提问的关键词重合度高」，
 * 不需要额外查询，用上下文里的历史就能算。
 *
 * <p>窗口大小与相似度阈值可以被预设覆盖（rules.repeatAsk.window /
 * rules.repeatAsk.threshold），这样「严格模式」和「宽松模式」才真的不一样，
 * 而不只是提示词写得凶一点。
 */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class RepeatAskRule implements InterventionRule {

    private static final int DEFAULT_WINDOW = 4;
    private static final double DEFAULT_THRESHOLD = 0.6;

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

        int window = intParam(ctx, "repeatAsk.window", DEFAULT_WINDOW);
        double threshold = doubleParam(ctx, "repeatAsk.threshold", DEFAULT_THRESHOLD);

        var userTurns = ctx.getHistory().stream()
                .filter(t -> "USER".equals(t.getRole()))
                .skip(Math.max(0, ctx.getHistory().stream()
                        .filter(t -> "USER".equals(t.getRole())).count() - window))
                .toList();

        long repeated = userTurns.stream()
                .filter(t -> similarity(t.getContent(), current) >= threshold)
                .count();

        // 触发次数也按窗口走：窗口 2 时问两次就该收一收了
        int trigger = Math.max(1, window / 2);
        if (repeated >= trigger) {
            return Optional.of(HelpDecision.of("L2", "REPEAT_ASK",
                    "这个问题你已经问了几次了，我先给方向，你顺着想想"));
        }
        return Optional.empty();
    }

    private int intParam(PipelineContext ctx, String key, int def) {
        Object v = ctx.getRuleParams() == null ? null : ctx.getRuleParams().get(key);
        if (v instanceof Number n) {
            return Math.max(1, n.intValue());
        }
        if (v != null) {
            try {
                return Math.max(1, (int) Double.parseDouble(String.valueOf(v)));
            } catch (NumberFormatException ignored) {
                log.debug("规则参数 {} 无法解析为数字，用默认值 {}", key, def);
            }
        }
        return def;
    }

    private double doubleParam(PipelineContext ctx, String key, double def) {
        Object v = ctx.getRuleParams() == null ? null : ctx.getRuleParams().get(key);
        if (v instanceof Number n) {
            return clamp(n.doubleValue());
        }
        if (v != null) {
            try {
                return clamp(Double.parseDouble(String.valueOf(v)));
            } catch (NumberFormatException ignored) {
                log.debug("规则参数 {} 无法解析为数字，用默认值 {}", key, def);
            }
        }
        return def;
    }

    /** 阈值必须落在 (0,1]，不然规则要么永不命中要么全命中 */
    private double clamp(double v) {
        if (v <= 0) {
            return 0.01;
        }
        return Math.min(v, 1.0);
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
