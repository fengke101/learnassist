package com.learnassist.support.ai.generate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 用 LLM 从知识块生成单选题。
 *
 * <p>三个工程上的取舍：
 * <ol>
 *   <li>温度压到 0.2——出题要稳定，不要每次换个花样</li>
 *   <li>要求纯 JSON 输出，但仍然要容错：模型爱包一层 ```json 代码块，
 *       也可能在 JSON 前后加一句「好的，这是题目」</li>
 *   <li>解析失败不抛异常，返回 null 由上层降级——题目生成失败不该让复习页崩掉</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuestionGenerator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ChatGenerator generator;

    /** 生成结果 */
    public record GeneratedQuestion(
            String stem,
            List<Option> options,
            String correctKey,
            String explanation
    ) {
        public record Option(String key, String text) {
        }
    }

    /**
     * @param content 知识块正文
     * @param ep      用于生成的端点
     * @return 解析失败或内容不完整时返回 null
     */
    public GeneratedQuestion generate(String content, ResolvedEndpoint ep) {
        String system = """
                你是出题老师。根据给定资料出一道单选题，考查对核心概念的理解，不要考记忆细节。
                只输出 JSON，不要任何解释、不要 markdown 代码块。格式：
                {"stem":"题干","options":[{"key":"A","text":"选项"},{"key":"B","text":"选项"},{"key":"C","text":"选项"},{"key":"D","text":"选项"}],"correctKey":"B","explanation":"解析"}
                """;

        String user = "资料：\n" + truncate(content, 1200);

        StringBuilder sb = new StringBuilder();
        try {
            generator.stream(
                    new ChatGenerator.GenerateRequest(ep, system, user, 0.2, 800),
                    sb::append,
                    u -> {
                    });
        } catch (Exception e) {
            log.warn("题目生成调用失败：{}", e.getMessage());
            return null;
        }

        return parse(sb.toString());
    }

    /** 从模型输出里抠出 JSON 并解析 */
    GeneratedQuestion parse(String raw) {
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
            String correctKey = root.path("correctKey").asText("").trim();
            String explanation = root.path("explanation").asText("").trim();

            List<GeneratedQuestion.Option> options = new ArrayList<>();
            JsonNode arr = root.path("options");
            if (arr.isArray()) {
                for (JsonNode n : arr) {
                    String key = n.path("key").asText("").trim();
                    String text = n.path("text").asText("").trim();
                    if (!key.isEmpty() && !text.isEmpty()) {
                        options.add(new GeneratedQuestion.Option(key, text));
                    }
                }
            }

            if (stem.isEmpty() || options.size() < 2 || correctKey.isEmpty()) {
                log.warn("题目结构不完整：stem={} options={} correctKey={}",
                        stem.length(), options.size(), correctKey);
                return null;
            }
            // 正确答案必须在选项里
            boolean keyExists = options.stream().anyMatch(o -> o.key().equalsIgnoreCase(correctKey));
            if (!keyExists) {
                log.warn("correctKey {} 不在选项里", correctKey);
                return null;
            }

            return new GeneratedQuestion(stem, options, correctKey.toUpperCase(), explanation);
        } catch (Exception e) {
            log.warn("题目 JSON 解析失败：{}", e.getMessage());
            return null;
        }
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
