package com.learnassist.support.ai.intent;

import com.learnassist.support.ai.PipelineContext;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 意图识别。
 *
 * <p>默认用规则：覆盖绝大多数场景，零成本零延迟，而且判错了容易定位。
 * 规则拿不准时退回 STUDY_HELP——多检索一次比误判成闲聊安全。
 */
@Component
public class IntentClassifier {

    /** 明确要答案的说法 */
    private static final List<String> DIRECT_HINTS = List.of(
            "直接告诉我", "直接说答案", "答案是什么", "别问了", "告诉我结果", "给答案");

    /** 追问的说法 */
    private static final List<String> FOLLOW_HINTS = List.of(
            "那", "这个", "为什么", "继续说", "然后呢", "还有吗", "举例", "再讲");

    /** 闲聊的说法 */
    private static final List<String> SMALL_HINTS = List.of(
            "你好", "谢谢", "在吗", "你是谁", "你能做什么");

    public Intent classify(PipelineContext ctx) {
        String q = ctx.getQuestion() == null ? "" : ctx.getQuestion().trim();
        if (q.isEmpty()) {
            return Intent.SMALL_TALK;
        }

        if (containsAny(q, DIRECT_HINTS)) {
            return Intent.DIRECT_ANSWER;
        }
        if (q.length() <= 12 && containsAny(q, SMALL_HINTS)) {
            return Intent.SMALL_TALK;
        }
        // 短问句且带追问词，且确实有历史，才算追问
        if (q.length() <= 16 && !ctx.getHistory().isEmpty() && startsWithAny(q, FOLLOW_HINTS)) {
            return Intent.FOLLOW_UP;
        }
        return Intent.STUDY_HELP;
    }

    private boolean containsAny(String text, List<String> words) {
        return words.stream().anyMatch(text::contains);
    }

    private boolean startsWithAny(String text, List<String> words) {
        return words.stream().anyMatch(text::startsWith);
    }
}
