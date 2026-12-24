package com.learnassist.support.ai.generate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 出卷（试卷）：按题型分节让模型出题，可选提供「参考试卷」文本模仿其题型风格/难度/表述。
 *
 * <p>为什么按题型分节多次调用、而不是一次让模型吐整张卷子：
 * <ul>
 *   <li>每节输出更短，JSON 不容易被截断/写坏；</li>
 *   <li>某一节解析失败只丢这一节，其余题型仍可成卷（failed 记入蓝图）；</li>
 *   <li>题型数量由用户明确指定，分节提示词能对每种题型给出最稳的格式约束。</li>
 * </ul>
 * 试卷与答案解析由本类渲染成 Markdown；结构化题目（sections）由上层存 paper_json。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaperGenerator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ChatGenerator generator;

    /**
     * @param ep           生成用端点
     * @param courseName   课程名
     * @param materialText 课程资料摘录（出题依据）
     * @param referenceText 参考试卷文本（可选；为空表示不出参考试卷）
     * @param typeCounts   每种题型的数量（SINGLE/MULTI/JUDGE/FILL/SHORT）
     * @return {sections:[{type,label,score,questions:[{type,stem,options,answer,explanation,score}]}], totalScore, questionCount, failed, durationMinutes}
     */
    public Map<String, Object> generate(ResolvedEndpoint ep, String courseName, String materialText,
                                        String referenceText, Map<String, Integer> typeCounts) {
        boolean deepseek = ep.baseUrl() != null && ep.baseUrl().toLowerCase().contains("deepseek");
        String thinking = deepseek ? "OFF" : null;
        String material = truncate(materialText, 2600);
        String reference = referenceText == null ? "" : truncate(referenceText.trim(), 2600);

        List<Map<String, Object>> sections = new ArrayList<>();
        int totalScore = 0;
        int totalQuestions = 0;
        int failed = 0;
        for (String type : QuestionTypes.PAPER_TYPES) {
            int req = typeCounts == null || typeCounts.get(type) == null ? 0 : typeCounts.get(type);
            if (req <= 0) {
                continue;
            }
            int count = Math.min(req, 15);
            String system = sectionSystemPrompt(type, count);
            String user = sectionUserPrompt(courseName, material, reference, type, count);
            int maxTokens = Math.min(6000, 700 + count * 280);
            StringBuilder sb = new StringBuilder();
            try {
                generator.stream(
                        new ChatGenerator.GenerateRequest(ep, system, user, 0.3, maxTokens, thinking),
                        sb::append,
                        u -> {
                        });
            } catch (Exception e) {
                log.warn("试卷生成[{}]调用失败：{}", type, e.getMessage());
                failed += count;
                continue;
            }
            List<Map<String, Object>> questions = parseQuestions(sb.toString(), type, count);
            if (questions.isEmpty()) {
                log.warn("试卷生成[{}]解析不到题目（{} 字符）", type, sb.length());
                failed += count;
                continue;
            }
            int sectionScore = 0;
            for (Map<String, Object> q : questions) {
                sectionScore += intVal(q.get("score"), QuestionTypes.defaultScore(type));
            }
            Map<String, Object> sec = new LinkedHashMap<>();
            sec.put("type", type);
            sec.put("label", QuestionTypes.sectionTitle(type));
            sec.put("score", sectionScore);
            sec.put("questions", questions);
            sections.add(sec);
            totalScore += sectionScore;
            totalQuestions += questions.size();
            if (questions.size() < count) {
                failed += count - questions.size();
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sections", sections);
        out.put("totalScore", totalScore);
        out.put("questionCount", totalQuestions);
        out.put("failed", failed);
        out.put("durationMinutes", defaultDuration(totalQuestions));
        return out;
    }

    private String sectionSystemPrompt(String type, int count) {
        String head = "你是命题老师，正在为学生出一份试卷。请出一节「" + QuestionTypes.sectionTitle(type)
                + "」，共 " + count + " 道题。\n"
                + "只输出 JSON，不要解释、不要 markdown 代码块。格式：\n"
                + "{\"questions\":[{\"stem\":\"题干\",\"options\":[{\"key\":\"A\",\"text\":\"选项\"}],\"answer\":\"B\",\"explanation\":\"解析\",\"score\":2}]}\n";
        String rule = switch (type) {
            case QuestionTypes.MULTI -> "本题型为多项选择题：每题 4~5 个选项，至少 2 个正确项；answer 写升序字母串（如 \"ABD\"）；score 默认 4 分；题干要明确是“以下说法正确的有”之类。";
            case QuestionTypes.JUDGE -> "本题型为判断题：不要 options；题干是一个可判对错的陈述句；answer 只能是 \"对\" 或 \"错\"；score 默认 1 分。";
            case QuestionTypes.FILL -> "本题型为填空题：不要 options；题干只留一处空格用 ____ 表示；answer 写简洁参考答案（同义写法用 | 分隔）；score 默认 2 分。";
            case QuestionTypes.SHORT -> "本题型为简答题：不要 options；answer 写分点式参考答案；explanation 写评分要点；score 默认 10 分。";
            case QuestionTypes.ESSAY -> "本题型为论述题：不要 options；题干用“试论述…”“结合…分析…”等设问，开放但有明确指向；answer 写分点论述参考答案（论点+论据/分析+结论）；explanation 写评分维度与要点；score 默认 15 分。";
            case QuestionTypes.ALGO -> "本题型为算法题：不要 options；题干给出完整问题描述、输入输出要求，必要时给示例或约束；answer 写算法思路、关键步骤（可含伪代码）及时间/空间复杂度；explanation 写评分要点；score 默认 15 分。";
            default -> "本题型为单项选择题：每题 4 个选项且只有 1 个正确项；answer 为单个大写字母；score 默认 2 分。";
        };
        return head + "要求：\n1. " + rule
                + "\n2. 题目内容必须依据提供的课程资料，可少量覆盖该课程通用知识，但不要编造资料里不存在的具体数字/结论。"
                + "\n3. 难度层次参考：约 60% 基础、30% 中等、10% 较难；本节的题不要重复考同一个知识点。"
                + "\n4. 每题必须给 explanation（解析）。"
                + "\n5. 如果提供了参考试卷：请参考它的设问方式、语言风格、难度层次与分值习惯（题量与题型以本节要求为准），不要照抄参考试卷原题。";
    }

    private String sectionUserPrompt(String courseName, String material, String reference, String type, int count) {
        StringBuilder sb = new StringBuilder();
        sb.append("课程：").append(courseName).append("\n");
        sb.append("请出 ").append(count).append(" 道").append(QuestionTypes.sectionTitle(type)).append("。\n\n");
        sb.append("【课程资料摘录】\n").append(material == null || material.isBlank() ? "（资料较少，请围绕该课程核心知识出题）" : material).append("\n\n");
        sb.append("【参考试卷摘录（可能为空）】\n").append(reference == null || reference.isBlank() ? "（未提供参考试卷）" : reference).append("\n");
        return sb.toString();
    }

    private List<Map<String, Object>> parseQuestions(String raw, String type, int want) {
        List<Map<String, Object>> out = new ArrayList<>();
        String json = extractJson(raw);
        if (json == null) {
            return out;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode arr = root.isArray() ? root : root.path("questions");
            if (!arr.isArray()) {
                return out;
            }
            for (JsonNode n : arr) {
                Map<String, Object> q = normalizeQuestion(n, type);
                if (q != null) {
                    out.add(q);
                }
                if (out.size() >= want) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("试卷题目 JSON 解析失败（{}）：{}", QuestionTypes.shortLabel(type), e.getMessage());
        }
        return out;
    }

    private Map<String, Object> normalizeQuestion(JsonNode n, String type) {
        String stem = n.path("stem").asText("").trim();
        if (stem.isEmpty()) {
            return null;
        }
        String explanation = truncate(n.path("explanation").asText("").trim(), 1000);
        String answerRaw = n.hasNonNull("answer") ? n.path("answer").asText("").trim()
                : n.path("correctKey").asText("").trim();
        List<Map<String, String>> options = readOptions(n.path("options"));
        String answer;
        switch (type) {
            case QuestionTypes.SINGLE -> {
                if (options.size() < 2) {
                    return null;
                }
                String keys = QuestionTypes.normalizeKeys(answerRaw);
                if (keys.length() != 1 || !hasKey(options, keys)) {
                    return null;
                }
                answer = keys;
            }
            case QuestionTypes.MULTI -> {
                if (options.size() < 2) {
                    return null;
                }
                String keys = QuestionTypes.normalizeKeys(answerRaw);
                if (keys.length() < 2 || !hasAllKeys(options, keys)) {
                    return null;
                }
                answer = keys;
            }
            case QuestionTypes.JUDGE -> {
                String judged = QuestionTypes.normalizeJudge(answerRaw);
                if (judged == null) {
                    return null;
                }
                options = new ArrayList<>();
                options.add(Map.of("key", "A", "text", "正确"));
                options.add(Map.of("key", "B", "text", "错误"));
                answer = judged;
            }
            case QuestionTypes.FILL, QuestionTypes.SHORT, QuestionTypes.ESSAY, QuestionTypes.ALGO -> {
                options = new ArrayList<>();
                answer = cleanAnswerText(answerRaw);
                if (answer.isEmpty()) {
                    return null;
                }
            }
            default -> {
                return null;
            }
        }
        int score = n.path("score").asInt(QuestionTypes.defaultScore(type));
        if (score <= 0) {
            score = QuestionTypes.defaultScore(type);
        }
        score = Math.min(score, 50);
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("type", type);
        q.put("stem", stem);
        q.put("options", options);
        q.put("answer", answer);
        q.put("explanation", explanation);
        q.put("score", score);
        return q;
    }

    private List<Map<String, String>> readOptions(JsonNode arr) {
        List<Map<String, String>> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) {
            return out;
        }
        Map<String, String> byKey = new LinkedHashMap<>();
        int auto = 0;
        for (JsonNode n : arr) {
            String text = n.path("text").asText("").trim();
            if (text.isEmpty()) {
                continue;
            }
            String key = n.path("key").asText("").trim().toUpperCase();
            if (!key.matches("[A-Z]")) {
                key = String.valueOf((char) ('A' + auto));
            }
            auto = Math.max(auto, key.charAt(0) - 'A' + 1);
            byKey.putIfAbsent(key, text);
            if (byKey.size() >= 8) {
                break;
            }
        }
        for (Map.Entry<String, String> e : byKey.entrySet()) {
            Map<String, String> o = new LinkedHashMap<>();
            o.put("key", e.getKey());
            o.put("text", e.getValue());
            out.add(o);
        }
        return out;
    }

    private boolean hasKey(List<Map<String, String>> options, String key) {
        for (Map<String, String> o : options) {
            if (key.equals(o.get("key"))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAllKeys(List<Map<String, String>> options, String keys) {
        for (int i = 0; i < keys.length(); i++) {
            if (!hasKey(options, String.valueOf(keys.charAt(i)))) {
                return false;
            }
        }
        return true;
    }

    /* ==================== Markdown 渲染 ==================== */

    /** 试卷正文（不含答案） */
    @SuppressWarnings("unchecked")
    public static String renderPaper(String title, String courseName, String referenceTitle,
                                     List<Map<String, Object>> sections, int totalScore,
                                     int questionCount, int durationMinutes) {
        String[] nums = {"一", "二", "三", "四", "五", "六", "七", "八"};
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(title).append("\n\n");
        sb.append("> 课程：").append(courseName).append(" · 满分 ").append(totalScore).append(" 分 · 共 ")
                .append(questionCount).append(" 题 · 建议用时 ").append(durationMinutes).append(" 分钟\n");
        if (referenceTitle != null && !referenceTitle.isBlank()) {
            sb.append("> 参考试卷：").append(referenceTitle).append("\n");
        }
        sb.append("\n---\n\n");
        int no = 1;
        for (int si = 0; si < sections.size(); si++) {
            Map<String, Object> sec = sections.get(si);
            String type = String.valueOf(sec.get("type"));
            List<Map<String, Object>> qs = (List<Map<String, Object>>) sec.get("questions");
            sb.append("## ").append(nums[si % nums.length]).append("、").append(QuestionTypes.sectionTitle(type))
                    .append("（共 ").append(qs == null ? 0 : qs.size()).append(" 题，共 ")
                    .append(intVal(sec.get("score"), 0)).append(" 分）\n\n");
            if (qs == null) {
                continue;
            }
            for (Map<String, Object> q : qs) {
                String stem = str(q.get("stem"));
                if (QuestionTypes.JUDGE.equals(type)) {
                    stem = stem + "（ ）";
                }
                sb.append(no++).append(". ").append(stem).append("\n");
                List<Map<String, Object>> opts = (List<Map<String, Object>>) q.get("options");
                if (opts != null && !opts.isEmpty()) {
                    for (Map<String, Object> o : opts) {
                        sb.append("   ").append(str(o.get("key"))).append(". ").append(str(o.get("text"))).append("\n");
                    }
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    /** 参考答案与解析 */
    @SuppressWarnings("unchecked")
    public static String renderAnswers(String title, List<Map<String, Object>> sections) {
        String[] nums = {"一", "二", "三", "四", "五", "六", "七", "八"};
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(title).append(" · 参考答案与解析\n\n");
        for (int si = 0; si < sections.size(); si++) {
            Map<String, Object> sec = sections.get(si);
            String type = String.valueOf(sec.get("type"));
            List<Map<String, Object>> qs = (List<Map<String, Object>>) sec.get("questions");
            sb.append("## ").append(nums[si % nums.length]).append("、").append(QuestionTypes.sectionTitle(type)).append("\n\n");
            if (qs == null) {
                continue;
            }
            int no = 1;
            for (Map<String, Object> q : qs) {
                String answer = str(q.get("answer"));
                if (QuestionTypes.FILL.equals(type) || QuestionTypes.isSubjective(type)) {
                    sb.append(no++).append(". 【参考答案】").append(answer).append("\n");
                } else if (QuestionTypes.JUDGE.equals(type)) {
                    sb.append(no++).append(". 【答案】").append(answer)
                            .append("（").append("A".equals(answer) ? "正确" : "错误").append("）\n");
                } else {
                    sb.append(no++).append(". 【答案】").append(answer).append("\n");
                }
                String exp = str(q.get("explanation"));
                if (!exp.isBlank()) {
                    sb.append("   【解析】").append(exp.replace("\n", "\n   ")).append("\n");
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    private static int defaultDuration(int questionCount) {
        int minutes = 20 + questionCount * 4;
        minutes = Math.max(30, Math.min(150, minutes));
        return (int) (Math.ceil(minutes / 5.0) * 5);
    }

    private static String cleanAnswerText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().replaceFirst("^(参考答案|答案|答)\\s*[:：]\\s*", "").trim();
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

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intVal(Object o, int def) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }
}
