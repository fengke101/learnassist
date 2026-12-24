package com.learnassist.support.ai.generate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * 主观题（简答 / 论述 / 算法）AI 判分：
 * 对照参考答案与评分要点，给出 0~100 得分与简短中文评语；得分 >= 60 视为答对。
 *
 * <p>模型不可用 / 返回格式不对时按「学生作答对参考答案的字符二元组覆盖度」做兜底估分，
 * 评语明确说明是估算，避免一道题因判分上游波动完全无法作答。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SubjectiveGrader {

    /** 及格线：主观题得分 >= 60 计入答对 */
    public static final int PASS_SCORE = 60;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ChatGenerator generator;

    public record GradeResult(int score, String feedback, boolean fallback) {
    }

    public GradeResult grade(String type, String stem, String reference, String rubric,
                             String userAnswer, ResolvedEndpoint ep) {
        String answer = userAnswer == null ? "" : userAnswer.trim();
        if (answer.isEmpty()) {
            return new GradeResult(0, "没有作答内容。", false);
        }
        if (ep == null) {
            return fallback(reference, rubric, answer);
        }
        String t = QuestionTypes.normalize(type);
        if (t == null || !QuestionTypes.isSubjective(t)) {
            t = QuestionTypes.SHORT;
        }
        String system = "你是严谨的阅卷老师，正在批改学生的" + QuestionTypes.sectionTitle(t) + "作答。\n"
                + "请对照参考答案与评分要点给分：score 为 0~100 的整数（按要点覆盖、正确性、逻辑/复杂度给分），"
                + "feedback 为简短中文评语（指出答到的关键点、遗漏或错误、改进建议，不超过 160 字）。\n"
                + "只输出 JSON，不要解释、不要 markdown 代码块：{\"score\":85,\"feedback\":\"评语\"}";
        StringBuilder user = new StringBuilder();
        user.append("题型：").append(QuestionTypes.sectionTitle(t)).append("\n");
        user.append("题干：\n").append(truncate(stem, 1600)).append("\n\n");
        user.append("参考答案：\n").append(truncate(reference, 2000)).append("\n\n");
        if (rubric != null && !rubric.isBlank()) {
            user.append("评分要点/解析：\n").append(truncate(rubric, 1000)).append("\n\n");
        }
        user.append("学生作答：\n").append(truncate(answer, 2400)).append("\n\n请给出评分 JSON。");

        boolean deepseek = ep.baseUrl() != null && ep.baseUrl().toLowerCase().contains("deepseek");
        String thinking = deepseek ? "OFF" : null;
        StringBuilder sb = new StringBuilder();
        try {
            generator.stream(
                    new ChatGenerator.GenerateRequest(ep, system, user.toString(), 0.1, 600, thinking),
                    sb::append,
                    u -> {
                    });
        } catch (Exception e) {
            log.warn("主观题 AI 判分调用失败（{}）：{}", t, e.getMessage());
            return fallback(reference, rubric, answer);
        }
        GradeResult parsed = parse(sb.toString());
        if (parsed == null) {
            log.warn("主观题 AI 判分结果无法解析（{}）：{}", t, truncate(sb.toString(), 160));
            return fallback(reference, rubric, answer);
        }
        return parsed;
    }

    GradeResult parse(String raw) {
        String json = extractJson(raw);
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode sn = root.path("score");
            if (sn.isMissingNode() || sn.isNull()) {
                return null;
            }
            double d;
            if (sn.isNumber()) {
                d = sn.asDouble();
            } else {
                String s = sn.asText("").trim().replace("%", "");
                if (s.isEmpty()) {
                    return null;
                }
                d = Double.parseDouble(s);
            }
            int score = (int) Math.round(d);
            score = Math.max(0, Math.min(100, score));
            String feedback = root.path("feedback").asText("").trim();
            if (feedback.isEmpty()) {
                feedback = "AI 评分 " + score + " 分。";
            }
            if (feedback.length() > 600) {
                feedback = feedback.substring(0, 600);
            }
            return new GradeResult(score, feedback, false);
        } catch (Exception e) {
            log.warn("主观题判分 JSON 解析失败：{}", e.getMessage());
            return null;
        }
    }

    /** AI 判分不可用时的兜底估分 */
    public GradeResult fallback(String reference, String rubric, String userAnswer) {
        String answer = userAnswer == null ? "" : userAnswer.trim();
        int score = heuristicScore(reference, rubric, answer);
        String feedback = "AI 判分服务暂不可用，已按参考答案要点覆盖度估算为 " + score
                + " 分；请对照参考答案与评分要点自检。";
        return new GradeResult(score, feedback, true);
    }

    /** 兜底启发式：参考答案任一备选被包含 → 100；否则按字符二元组覆盖度估算 */
    int heuristicScore(String reference, String rubric, String userAnswer) {
        String user = keepText(userAnswer);
        if (user.isEmpty()) {
            return 0;
        }
        if (reference != null) {
            for (String alt : QuestionTypes.fillAlternatives(reference)) {
                String a = keepText(alt);
                if (!a.isEmpty() && (user.equals(a) || user.contains(a))) {
                    return 100;
                }
            }
        }
        String ref = keepText(reference) + keepText(rubric);
        if (ref.isEmpty()) {
            return Math.max(0, Math.min(100, 30 + user.length()));
        }
        Set<String> refGrams = bigrams(ref);
        if (refGrams.isEmpty()) {
            return Math.max(0, Math.min(100, 30 + user.length()));
        }
        Set<String> userGrams = bigrams(user);
        int hit = 0;
        for (String g : refGrams) {
            if (userGrams.contains(g)) {
                hit++;
            }
        }
        double coverage = (double) hit / refGrams.size();
        int score = (int) Math.round(Math.min(100, coverage * 160));
        if (user.length() >= 40) {
            score = Math.min(100, score + 5);
        }
        return Math.max(0, Math.min(100, score));
    }

    private static String keepText(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase().replaceAll("[^\\p{IsHan}a-z0-9]", "");
    }

    private static Set<String> bigrams(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) {
            return out;
        }
        for (int i = 0; i + 1 < s.length(); i++) {
            out.add(s.substring(i, i + 2));
        }
        return out;
    }

    private static String extractJson(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) {
                s = s.substring(nl + 1);
            }
            int end = s.lastIndexOf("```");
            if (end > 0) {
                s = s.substring(0, end);
            }
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return s.substring(start, end + 1);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
