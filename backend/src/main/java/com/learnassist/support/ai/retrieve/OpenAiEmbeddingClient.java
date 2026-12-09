package com.learnassist.support.ai.retrieve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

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

/**
 * OpenAI 兼容的 /embeddings 客户端。
 *
 * <p>与生成层不同，这里手写 HTTP：只需要一个 POST，用框架反而要为它引入抽象。
 */
@Slf4j
@Component
public class OpenAiEmbeddingClient implements EmbeddingClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Override
    public float[] embed(String text, ResolvedEndpoint ep) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", ep.modelKey());
        body.put("input", text);
        // 部分模型支持自定义维度，端点里配了就透传
        if (ep.params().containsKey("dimensions")) {
            body.put("dimensions", ep.params().get("dimensions"));
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(joinUrl(ep.baseUrl(), "/embeddings")))
                .timeout(Duration.ofMillis(ep.timeoutMs()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + ep.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(
                        MAPPER.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 400) {
            throw new IllegalStateException("向量化失败 HTTP " + resp.statusCode() + "：" + resp.body());
        }

        JsonNode root = MAPPER.readTree(resp.body());
        JsonNode arr = root.path("data").path(0).path("embedding");
        if (!arr.isArray()) {
            throw new IllegalStateException("返回里没有 embedding 字段");
        }
        List<Float> values = new ArrayList<>(arr.size());
        for (JsonNode n : arr) {
            values.add((float) n.asDouble());
        }
        float[] out = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            out[i] = values.get(i);
        }
        return out;
    }

    private String joinUrl(String base, String path) {
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return b + (path.startsWith("/") ? path : "/" + path);
    }
}
