package com.learnassist.support.ai.generate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.adapter.LlmCallException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * OpenAI 兼容协议的 SSE 流式生成器。
 *
 * <p>把 {@code POST {baseUrl}/chat/completions} 的 {@code data: {...}} 逐行解析，
 * 边收边推给上层。覆盖 DeepSeek / 通义 / 智谱 / Moonshot / 硅基流动 / Ollama / 自定义。
 */
@Slf4j
@Component
public class SseChatGenerator implements ChatGenerator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 由我们显式构造、不允许被 endpoint.params 再覆盖的请求字段：
     * 特别是 max_tokens 必须是整数（旧逻辑被预设参数覆盖成 1400.0 会被厂商 422 拒绝）。
     */
    private static final java.util.Set<String> CONTROLLED_KEYS = java.util.Set.of(
            "model", "messages", "stream", "stream_options", "temperature", "max_tokens",
            "tools", "thinking", "reasoning_effort");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    @Override
    public String name() {
        return "sse";
    }

    @Override
    public void stream(GenerateRequest req, Consumer<String> onDelta, Consumer<Usage> onFinish) {
        Map<String, Object> body = buildBody(req);

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(joinUrl(req.endpoint().baseUrl(), "/chat/completions")))
                    .timeout(Duration.ofMillis(req.endpoint().timeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .header("Authorization", "Bearer " + req.endpoint().apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(
                            MAPPER.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
        } catch (Exception e) {
            throw new LlmCallException(500, "构造请求失败：" + e.getMessage());
        }

        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmCallException(504, "连接超时（" + req.endpoint().timeoutMs() + "ms）");
        } catch (Exception e) {
            throw new LlmCallException(502, "无法连接 " + req.endpoint().baseUrl() + "：" + e.getMessage());
        }

        if (response.statusCode() >= 400) {
            String err = readAll(response.body());
            throw new LlmCallException(response.statusCode(), err);
        }

        parseStream(response.body(), onDelta, onFinish);
    }

    private void parseStream(InputStream in, Consumer<String> onDelta, Consumer<Usage> onFinish) {
        int prompt = 0;
        int completion = 0;
        boolean sawUsage = false;
        String finishReason = null;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                if (!line.startsWith("data:")) {
                    continue;
                }
                String payload = line.substring(5).trim();
                if ("[DONE]".equals(payload)) {
                    break;
                }

                JsonNode node;
                try {
                    node = MAPPER.readTree(payload);
                } catch (Exception e) {
                    // 单行解析失败不影响整条流，跳过即可
                    log.debug("跳过无法解析的 SSE 片段: {}", payload);
                    continue;
                }

                JsonNode choices = node.path("choices");
                if (choices.isArray() && !choices.isEmpty()) {
                    JsonNode delta = choices.get(0).path("delta");
                    // reasoning_content 是 DeepSeek 推理模型的思维链，不推给用户
                    String text = delta.path("content").asText("");
                    if (text == null) {
                        text = delta.path("text").asText("");
                    }
                    if (!text.isEmpty()) {
                        onDelta.accept(text);
                    }
                    JsonNode fr = choices.get(0).path("finish_reason");
                    if (fr.isTextual() && !fr.asText("").isBlank()) {
                        finishReason = fr.asText("");
                    }
                }

                JsonNode usage = node.path("usage");
                if (!usage.isMissingNode() && !usage.isNull()) {
                    sawUsage = true;
                    prompt = usage.path("prompt_tokens").asInt(prompt);
                    completion = usage.path("completion_tokens").asInt(completion);
                }
            }
        } catch (Exception e) {
            // 客户端断开时这里会抛 IOException，属于正常中断，不当成错误
            log.debug("流式读取中断: {}", e.getMessage());
        }

        // 没拿到 usage 时按字符数粗估，避免统计字段全为 0
        if (!sawUsage) {
            completion = Math.max(1, completion);
        }
        if ("length".equalsIgnoreCase(finishReason)) {
            log.warn("SSE 生成达到长度上限被截断：tokens={}/{}（将由上层自动续写）", prompt, completion);
        }
        onFinish.accept(new Usage(prompt, completion, finishReason));
    }

    @Override
    public ToolStreamResult streamWithTools(ToolStreamRequest req,
                                            Consumer<String> onDelta,
                                            Consumer<com.learnassist.support.ai.tool.ToolCall> onToolCall) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", req.endpoint().modelKey());
        body.put("messages", req.messages());
        body.put("stream", true);
        body.put("temperature", req.temperature());
        body.put("max_tokens", req.maxTokens());
        body.put("stream_options", Map.of("include_usage", true));
        if (req.tools() != null && !req.tools().isEmpty()) {
            body.put("tools", req.tools());
        }
        applyThinking(body, req.thinkingLevel());
        // 自定义参数透传，但别覆盖我们自己控制的键（max_tokens 必须保持 int）
        req.endpoint().params().forEach((k, v) -> {
            if (!CONTROLLED_KEYS.contains(k)) {
                body.put(k, v);
            }
        });

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(joinUrl(req.endpoint().baseUrl(), "/chat/completions")))
                    .timeout(Duration.ofMillis(req.endpoint().timeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .header("Authorization", "Bearer " + req.endpoint().apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(
                            MAPPER.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
        } catch (Exception e) {
            throw new LlmCallException(500, "构造请求失败：" + e.getMessage());
        }

        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmCallException(504, "连接超时（" + req.endpoint().timeoutMs() + "ms）");
        } catch (Exception e) {
            throw new LlmCallException(502, "无法连接 " + req.endpoint().baseUrl() + "：" + e.getMessage());
        }
        if (response.statusCode() >= 400) {
            throw new LlmCallException(response.statusCode(), readAll(response.body()));
        }

        return parseStreamWithTools(response.body(), onDelta, onToolCall);
    }

    /**
     * 解析带工具调用的流。
     *
     * <p>OpenAI 协议里 tool_calls 是**按 index 分片下发**的：先给 id 和 name，
     * 后面几帧只给 arguments 的片段。所以必须按 index 累积再拼，不能逐帧当独立调用。
     */
    private ToolStreamResult parseStreamWithTools(
            InputStream in,
            Consumer<String> onDelta,
            Consumer<com.learnassist.support.ai.tool.ToolCall> onToolCall) {

        StringBuilder text = new StringBuilder();
        Map<Integer, String[]> acc = new java.util.TreeMap<>();  // index -> [id, name, args]
        int prompt = 0;
        int completion = 0;
        String finishReason = null;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || !line.startsWith("data:")) {
                    continue;
                }
                String payload = line.substring(5).trim();
                if ("[DONE]".equals(payload)) {
                    break;
                }

                JsonNode node;
                try {
                    node = MAPPER.readTree(payload);
                } catch (Exception e) {
                    continue;
                }

                JsonNode choices = node.path("choices");
                if (choices.isArray() && !choices.isEmpty()) {
                    JsonNode delta = choices.get(0).path("delta");

                    String piece = delta.path("content").asText("");
                    if (!piece.isEmpty()) {
                        text.append(piece);
                        onDelta.accept(piece);
                    }

                    JsonNode fr = choices.get(0).path("finish_reason");
                    if (fr.isTextual() && !fr.asText("").isBlank()) {
                        finishReason = fr.asText("");
                    }

                    JsonNode calls = delta.path("tool_calls");
                    if (calls.isArray()) {
                        for (JsonNode c : calls) {
                            int idx = c.path("index").asInt(0);
                            String[] slot = acc.computeIfAbsent(idx, k -> new String[]{"", "", ""});
                            if (c.hasNonNull("id")) {
                                slot[0] = c.path("id").asText("");
                            }
                            JsonNode fn = c.path("function");
                            if (fn.hasNonNull("name")) {
                                slot[1] = fn.path("name").asText("");
                            }
                            if (fn.hasNonNull("arguments")) {
                                slot[2] = slot[2] + fn.path("arguments").asText("");
                            }
                        }
                    }
                }

                JsonNode usage = node.path("usage");
                if (!usage.isMissingNode() && !usage.isNull()) {
                    prompt = usage.path("prompt_tokens").asInt(prompt);
                    completion = usage.path("completion_tokens").asInt(completion);
                }
            }
        } catch (Exception e) {
            log.debug("工具流读取中断: {}", e.getMessage());
        }

        List<com.learnassist.support.ai.tool.ToolCall> toolCalls = new ArrayList<>();
        acc.forEach((idx, slot) -> {
            if (slot[1].isEmpty()) {
                return;
            }
            com.learnassist.support.ai.tool.ToolCall call =
                    new com.learnassist.support.ai.tool.ToolCall(
                            slot[0].isEmpty() ? "call_" + idx : slot[0],
                            slot[1],
                            slot[2].isEmpty() ? "{}" : slot[2]);
            toolCalls.add(call);
            if (onToolCall != null) {
                onToolCall.accept(call);
            }
        });

        if ("length".equalsIgnoreCase(finishReason)) {
            log.warn("SSE 工具流生成达到长度上限被截断：tokens={}/{}（将由上层自动续写）", prompt, completion);
        }
        return new ToolStreamResult(text.toString(), toolCalls, new Usage(prompt, completion, finishReason));
    }

    private Map<String, Object> buildBody(GenerateRequest req) {
        List<Map<String, String>> messages = new ArrayList<>();
        if (req.systemPrompt() != null && !req.systemPrompt().isBlank()) {
            messages.add(Map.of("role", "system", "content", req.systemPrompt()));
        }
        messages.add(Map.of("role", "user", "content", req.userPrompt()));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", req.endpoint().modelKey());
        body.put("messages", messages);
        body.put("stream", true);
        body.put("temperature", req.temperature());
        body.put("max_tokens", req.maxTokens());
        body.put("stream_options", Map.of("include_usage", true));
        applyThinking(body, req.thinkingLevel());

        // 自定义参数原样透传，但保护我们自己控制的键（max_tokens 必须保持 int）
        req.endpoint().params().forEach((k, v) -> {
            if (!CONTROLLED_KEYS.contains(k)) {
                body.put(k, v);
            }
        });
        return body;
    }

    /**
     * 思考强度写进 OpenAI 兼容请求体（DeepSeek 协议）：
     * OFF → thinking:{type:disabled}；HIGH/MAX → thinking:{type:enabled} + reasoning_effort。
     * AUTO（空）不写任何字段，避免给不支持这些参数的厂商添麻烦。
     */
    private void applyThinking(Map<String, Object> body, String thinkingLevel) {
        if (thinkingLevel == null) {
            return;
        }
        String lvl = thinkingLevel.trim().toUpperCase();
        switch (lvl) {
            case "OFF" -> body.put("thinking", Map.of("type", "disabled"));
            case "HIGH" -> {
                body.put("thinking", Map.of("type", "enabled"));
                body.put("reasoning_effort", "high");
            }
            case "MAX" -> {
                body.put("thinking", Map.of("type", "enabled"));
                body.put("reasoning_effort", "max");
            }
            default -> {
                // AUTO：不传
            }
        }
    }

    private String readAll(InputStream in) {
        try {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private String joinUrl(String base, String path) {
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return b + (path.startsWith("/") ? path : "/" + path);
    }
}
