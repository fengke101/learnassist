package com.learnassist.support.llm.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * OpenAI 兼容协议的适配器。
 *
 * <p>覆盖数据库里 8 个厂商中的 7 个：DeepSeek / OpenAI / 通义 / 智谱 /
 * Moonshot / 硅基流动 / 自定义。Ollama 也提供 /v1 兼容端点，同样走这里。
 *
 * <p>为什么手写 HTTP 而不用 Spring AI 的客户端：这个适配器只做两件事——
 * 拉模型列表和连通性探测，两家厂商的返回格式即使有差异也很好兼容。
 * 用框架反而要为这两个边角功能引入一套抽象。
 * 真正的对话生成在 generate 包里用 Spring AI，那里才值得上框架。
 */
@Slf4j
@Component
public class OpenAiCompatAdapter implements LlmAdapter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public String protocol() {
        return "OPENAI_COMPAT";
    }

    @Override
    public List<RemoteModel> listModels(ResolvedEndpoint ep) {
        String url = joinUrl(ep.baseUrl(), ep.modelsPath());
        HttpRequest request = baseRequest(ep, url).GET().build();

        HttpResponse<String> response = send(request, ep);

        if (response.statusCode() == 404 || response.statusCode() == 405) {
            // 厂商没实现 /models，交由上层降级到预设列表
            log.debug("{} 未提供 {}，降级到预设模型列表", ep.describe(), url);
            return List.of();
        }
        if (response.statusCode() >= 400) {
            throw new LlmCallException(response.statusCode(), response.body());
        }

        try {
            JsonNode root = MAPPER.readTree(response.body());
            JsonNode data = root.path("data");
            List<RemoteModel> out = new ArrayList<>();
            if (data.isArray()) {
                for (JsonNode node : data) {
                    String id = node.path("id").asText(null);
                    if (id == null || id.isBlank()) {
                        continue;
                    }
                    String owned = node.path("owned_by").asText(null);
                    Integer ctx = node.has("context_length") ? node.path("context_length").asInt() : null;
                    out.add(new RemoteModel(id, owned, ctx));
                }
            } else if (root.isArray()) {
                // 少数网关直接返回数组
                for (JsonNode node : root) {
                    String id = node.path("id").asText(node.asText(null));
                    if (id != null && !id.isBlank()) {
                        out.add(new RemoteModel(id, null, null));
                    }
                }
            }
            return out;
        } catch (Exception e) {
            throw new LlmCallException(502, "无法解析模型列表：" + e.getMessage());
        }
    }

    @Override
    public ConnectionTest test(ResolvedEndpoint ep) {
        long start = System.currentTimeMillis();
        // 先拉模型列表：能拿到就说明地址与 Key 都对
        List<RemoteModel> models = listModels(ep);
        int latency = (int) (System.currentTimeMillis() - start);

        List<String> ids = models.stream().map(RemoteModel::id).toList();
        boolean modelExists = ids.isEmpty() || ids.contains(ep.modelKey());
        if (!modelExists) {
            log.warn("{} 的模型 {} 不在厂商返回的列表里，可能仍需手动确认", ep.describe(), ep.modelKey());
        }
        return new ConnectionTest(true, latency, ids, null, null, null);
    }

    private HttpRequest.Builder baseRequest(ResolvedEndpoint ep, String url) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(ep.timeoutMs()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json");
        if (ep.apiKey() != null && !ep.apiKey().isBlank()) {
            builder.header("Authorization", "Bearer " + ep.apiKey());
        }
        return builder;
    }

    private HttpResponse<String> send(HttpRequest request, ResolvedEndpoint ep) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LlmCallException(504, "请求超时（" + ep.timeoutMs() + "ms）");
        } catch (Exception e) {
            throw new LlmCallException(502, "无法连接 " + ep.baseUrl() + "：" + e.getMessage());
        }
    }

    /** 拼接 baseUrl 与路径，避免出现双斜杠或漏斜杠 */
    static String joinUrl(String base, String path) {
        if (base == null) {
            throw new LlmCallException(400, "Base URL 不能为空");
        }
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String p = path == null || path.isBlank() ? "/models" : path;
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return b + p;
    }
}
