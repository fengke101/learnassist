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
 * 用 LLM 从知识块生成题目：支持单选 / 多选 / 判断 / 填空 / 简答。
 *
 * <p>约定与取舍：
 * <ol>
 *   <li>温度压到 0.25——出题要稳定，不要每次换个花样；</li>
 *   <li>要求纯 JSON 输出，但容错：模型爱包一层 ```json 代码块，也可能在 JSON 前后加一句话；</li>
 *   <li>解析失败不抛异常，返回 null 由上层降级/兜底；</li>
 *   <li>判断题统一存成选项 A=正确 / B=错误，correctKey=A/B，方便和选择题共用答题 UI；</li>
 *   <li>填空题/简答题把参考答案放在 answerText（选择题 correctKey 存字母，多选为升序字母串如 ABD）。</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuestionGenerator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ChatGenerator generator;

    /** 生成结果（point = 提炼出的知识点名称，用作复习项标题） */
    public record GeneratedQuestion(
            String point,
            String type,
            String stem,
            List<Option> options,
            /** 选择题/判断题：SINGLE 单字母、MULTI 升序字母串（如 ABD）、JUDGE A/B */
            String correctKey,
            /** 填空题/简答题：参考答案（填空可用 | 分隔可接受写法） */
            String answerText,
            String explanation
    ) {
        public record Option(String key, String text) {
        }
    }

    /** 默认生成单选题（兼容旧调用：对话里的出题工具、旧题库重生成） */
    public GeneratedQuestion generate(String content, ResolvedEndpoint ep) {
        return generate(content, ep, QuestionTypes.SINGLE);
    }

    /**
     * @param content 知识块正文（或带主题/课程/已有题干提示的聚焦文本）
     * @param ep      用于生成的端点
     * @param typeRaw 题型（单选/多选/判断/填空/简答，或对应英文）；无法识别按单选
     * @return 解析失败或内容不完整时返回 null
     */
    public GeneratedQuestion generate(String content, ResolvedEndpoint ep, String typeRaw) {
        String type = QuestionTypes.normalize(typeRaw);
        if (type == null || !QuestionTypes.PAPER_TYPES.contains(type)) {
            type = QuestionTypes.SINGLE;
        }

        String system = systemPrompt(type);
        String user = "资料：\n" + truncate(content, 1600);

        // DeepSeek 端点出题时关闭深度思考：更快更稳定，避免生成时超时
        boolean deepseek = ep.baseUrl() != null && ep.baseUrl().toLowerCase().contains("deepseek");
        String thinking = deepseek ? "OFF" : null;

        // 简答/论述/算法题参考答案较长（算法含伪代码与复杂度），给更长的输出预算，避免 JSON 被截断导致解析失败
        int maxTokens = QuestionTypes.isSubjective(type) ? 1800 : 900;
        StringBuilder sb = new StringBuilder();
        try {
            generator.stream(
                    new ChatGenerator.GenerateRequest(ep, system, user, 0.25, maxTokens, thinking),
                    sb::append,
                    u -> {
                    });
        } catch (Exception e) {
            log.warn("题目生成调用失败（{}）：{}", QuestionTypes.shortLabel(type), e.getMessage());
            return null;
        }
        return parse(sb.toString(), type);
    }

    private String systemPrompt(String type) {
        String head = "你是出题老师。根据给定资料出一道" + QuestionTypes.sectionTitle(type)
                + "，考查对核心概念的理解与实际运用，不要考死记硬背的细节。\n"
                + "只输出 JSON，不要任何解释、不要 markdown 代码块。格式：\n";
        return switch (type) {
            case QuestionTypes.MULTI -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"题干\",\"options\":[{\"key\":\"A\",\"text\":\"选项\"},{\"key\":\"B\",\"text\":\"选项\"},{\"key\":\"C\",\"text\":\"选项\"},{\"key\":\"D\",\"text\":\"选项\"}],\"answer\":\"ABD\",\"explanation\":\"解析\"}\n"
                    + "要求：多项选择题，4~5 个选项，至少 2 个正确项；answer 为按字母升序排列的正确选项（例如 \"ABD\"）；题干表述要像“下列说法正确的有”。";
            case QuestionTypes.JUDGE -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"陈述句\",\"answer\":\"对\",\"explanation\":\"解析\"}\n"
                    + "要求：判断题，题干是一个可判对错的陈述句；answer 只能是 \"对\" 或 \"错\"；不要输出 options。";
            case QuestionTypes.FILL -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"含一处 ____ 的题干\",\"answer\":\"参考答案\",\"explanation\":\"解析\"}\n"
                    + "要求：填空题，题干只留一处空格用 ____ 表示；answer 写最简洁的参考答案，若有可接受的同义写法用 | 分隔（例如 \"先来先服务|FCFS\"）；不要输出 options。";
            case QuestionTypes.SHORT -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"题干\",\"answer\":\"参考答案要点\",\"explanation\":\"评分要点\"}\n"
                    + "要求：简答题，题干明确限定作答范围；answer 给出分点式参考答案（可用 1. 2. 3. 分点）；explanation 写评分要点（哪些关键点必须答到）；不要输出 options。";
            case QuestionTypes.ESSAY -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"论述题干\",\"answer\":\"分点论述参考答案\",\"explanation\":\"评分要点\"}\n"
                    + "要求：论述题，考查综合分析、论证与联系实际的能力；题干用“试论述…”“结合…分析…”等设问，开放但有明确作答指向；answer 给出结构化的分点论述参考答案（论点 + 论据/分析 + 结论）；explanation 写评分维度与要点（论点完整性、论据、逻辑、结论）；不要输出 options。";
            case QuestionTypes.ALGO -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"算法题干（含问题描述、输入输出与必要示例/约束）\",\"answer\":\"算法思路、步骤/伪代码与复杂度\",\"explanation\":\"评分要点\"}\n"
                    + "要求：算法设计与分析题，题干给出完整的问题背景、输入输出要求，必要时给示例或数据规模约束；answer 给出算法思路、关键步骤（可含伪代码）以及时间/空间复杂度分析；explanation 写评分要点（思路正确性、边界条件、复杂度）；不要输出 options。";
            default -> head
                    + "{\"point\":\"知识点名称（不超过20字）\",\"stem\":\"题干\",\"options\":[{\"key\":\"A\",\"text\":\"选项\"},{\"key\":\"B\",\"text\":\"选项\"},{\"key\":\"C\",\"text\":\"选项\"},{\"key\":\"D\",\"text\":\"选项\"}],\"answer\":\"B\",\"explanation\":\"解析\"}\n"
                    + "要求：单项选择题，4 个选项且只有 1 个正确；answer 为单个大写字母。";
        };
    }

    /** 从模型输出里抠出 JSON 并解析成对应题型的题目 */
    GeneratedQuestion parse(String raw, String typeRaw) {
        String type = QuestionTypes.normalize(typeRaw);
        if (type == null) {
            type = QuestionTypes.SINGLE;
        }
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String json = extractJson(raw);
        if (json == null) {
            log.warn("题目生成结果里找不到 JSON：{}", truncate(raw, 200));
            return null;
        }

        try {
            JsonNode root = MAPPER.readTree(json);
            String stem = root.path("stem").asText("").trim();
            String explanation = root.path("explanation").asText("").trim();
            String point = root.path("point").asText("").trim();

            // answer 是新字段；兼容模型写成 correctKey 的情况
            String answerRaw = root.hasNonNull("answer")
                    ? root.path("answer").asText("").trim()
                    : root.path("correctKey").asText("").trim();

            List<GeneratedQuestion.Option> options = readOptions(root.path("options"));

            String correctKey = null;
            String answerText = null;
            switch (type) {
                case QuestionTypes.SINGLE -> {
                    if (options.size() < 2) {
                        log.warn("单选题选项不足：{}", options.size());
                        return null;
                    }
                    String keys = QuestionTypes.normalizeKeys(answerRaw);
                    if (keys.length() != 1 || !optionKeys(options).contains(keys)) {
                        log.warn("单选题答案不合法：answer={} options={}", answerRaw, optionKeys(options));
                        return null;
                    }
                    correctKey = keys;
                }
                case QuestionTypes.MULTI -> {
                    if (options.size() < 2) {
                        log.warn("多选题选项不足：{}", options.size());
                        return null;
                    }
                    String keys = QuestionTypes.normalizeKeys(answerRaw);
                    if (keys.length() < 2 || !optionKeys(options).containsAll(letters(keys))) {
                        log.warn("多选题答案不合法：answer={} options={}", answerRaw, optionKeys(options));
                        return null;
                    }
                    correctKey = keys;
                }
                case QuestionTypes.JUDGE -> {
                    String judge = QuestionTypes.normalizeJudge(answerRaw);
                    if (judge == null) {
                        log.warn("判断题答案无法识别：{}", answerRaw);
                        return null;
                    }
                    options = List.of(new GeneratedQuestion.Option("A", "正确"), new GeneratedQuestion.Option("B", "错误"));
                    correctKey = judge;
                }
                case QuestionTypes.FILL -> {
                    options = List.of();
                    answerText = cleanAnswerText(answerRaw);
                    if (answerText.isEmpty()) {
                        log.warn("填空题缺少参考答案");
                        return null;
                    }
                }
                case QuestionTypes.SHORT, QuestionTypes.ESSAY, QuestionTypes.ALGO -> {
                    options = List.of();
                    answerText = cleanAnswerText(answerRaw);
                    if (answerText.isEmpty()) {
                        log.warn("{}缺少参考答案", QuestionTypes.sectionTitle(type));
                        return null;
                    }
                }
                default -> {
                    return null;
                }
            }

            if (stem.isEmpty()) {
                log.warn("题目缺少题干");
                return null;
            }
            if (point.isEmpty()) {
                // 模型没给知识点名：从题干提炼一个短名（去掉末尾问号/标点）
                point = stem.replaceAll("[？?。.！!：:，,；;\\s]+$", "");
                if (point.length() > 20) {
                    point = point.substring(0, 20);
                }
            }
            if (point.length() > 60) {
                point = point.substring(0, 60);
            }
            if (explanation.length() > 1500) {
                explanation = explanation.substring(0, 1500);
            }
            if (answerText != null && answerText.length() > 2000) {
                answerText = answerText.substring(0, 2000);
            }
            return new GeneratedQuestion(point, type, stem, options, correctKey, answerText, explanation);
        } catch (Exception e) {
            log.warn("题目 JSON 解析失败（{}）：{}", QuestionTypes.shortLabel(type), e.getMessage());
            return null;
        }
    }

    /** 读取选项：去重、补全缺失的 A/B/C... 字母、转大写 */
    private List<GeneratedQuestion.Option> readOptions(JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return new ArrayList<>();
        }
        Map<String, String> byKey = new LinkedHashMap<>();
        int auto = 0;
        for (JsonNode n : arr) {
            String text = n.path("text").asText("").trim();
            if (text.isEmpty()) {
                continue;
            }
            String key = n.path("key").asText("").trim().toUpperCase();
            if (key.isEmpty() || !key.matches("[A-Z]")) {
                key = String.valueOf((char) ('A' + auto));
            }
            auto = Math.max(auto, key.charAt(0) - 'A' + 1);
            if (!byKey.containsKey(key)) {
                byKey.put(key, text);
            }
            if (byKey.size() >= 8) {
                break;
            }
        }
        List<GeneratedQuestion.Option> out = new ArrayList<>();
        for (Map.Entry<String, String> e : byKey.entrySet()) {
            out.add(new GeneratedQuestion.Option(e.getKey(), e.getValue()));
        }
        return out;
    }

    private java.util.Set<String> optionKeys(List<GeneratedQuestion.Option> options) {
        java.util.Set<String> set = new java.util.LinkedHashSet<>();
        for (GeneratedQuestion.Option o : options) {
            set.add(o.key());
        }
        return set;
    }

    private List<String> letters(String keys) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < keys.length(); i++) {
            out.add(String.valueOf(keys.charAt(i)));
        }
        return out;
    }

    /** 去掉模型常加在答案前面的“答案：/参考答案：/答：”并修剪空白 */
    static String cleanAnswerText(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        s = s.replaceFirst("^(参考答案|答案|答)\\s*[:：]\\s*", "");
        return s.trim();
    }

    /** 从可能带前后缀的文本里截出最外层的 {...} */
    private String extractJson(String raw) {
        String s = raw.trim();
        // 去掉 markdown 代码块围栏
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

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
