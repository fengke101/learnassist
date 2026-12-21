package com.learnassist.support.doc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用「视觉对话模型」直接识图：把图片以 data URL 塞进 OpenAI 兼容的 chat/completions 多模态消息，
 * 让模型直接返回图片里的文字（不再走外部 OCR 服务的原始字节协议）。
 *
 * <p>只有模型在链接里标记了 vision 才会被 ExternalOcrParser 选到这里。
 */
@Slf4j
@Component
public class VisionOcrClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);

    public DocumentParser.ParsedDocument recognize(Path file, String baseUrl, String apiKey,
                                                   String modelKey, String mime) throws Exception {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("所选视觉模型所在的链接没有 Base URL");
        }
        if (modelKey == null || modelKey.isBlank()) {
            throw new IllegalStateException("所选视觉模型缺少模型名");
        }
        String b64;
        try {
            b64 = Base64.getEncoder().encodeToString(Files.readAllBytes(file));
        } catch (Exception e) {
            throw new IllegalStateException("读取图片失败：" + e.getMessage(), e);
        }
        String mt = mime == null || mime.isBlank() ? "image/png" : mime;

        Map<String, Object> imageUrl = new LinkedHashMap<>();
        imageUrl.put("url", "data:" + mt + ";base64," + b64);
        List<Map<String, Object>> userContent = new ArrayList<>();
        userContent.add(Map.of("type", "text",
                "text", "请识别这张图片里的全部文字，按自然阅读顺序输出；不要解释、不要添加原文没有的内容。"));
        userContent.add(Map.of("type", "image_url", "image_url", imageUrl));

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system",
                "content", "你是 OCR 文字识别引擎。只输出图片中识别到的文字，按自然阅读顺序分行；看不清的字不要猜测；不要输出 Markdown 代码块或额外说明。"));
        messages.add(Map.of("role", "user", "content", userContent));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", modelKey);
        body.put("messages", messages);
        body.put("temperature", 0.1);
        body.put("max_tokens", 2048);
        body.put("stream", false);

        String url = baseUrl.trim().replaceAll("/+$", "") + "/chat/completions";
        HttpRequest request;
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json");
            if (apiKey != null && !apiKey.isBlank()) {
                b.header("Authorization", "Bearer " + apiKey.trim());
            }
            request = b.POST(HttpRequest.BodyPublishers.ofString(
                    JSON.writeValueAsString(body), StandardCharsets.UTF_8)).build();
        } catch (Exception e) {
            throw new IllegalStateException("视觉模型地址无效：" + baseUrl, e);
        }

        HttpResponse<String> resp;
        try {
            resp = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("视觉模型请求被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("调用视觉模型失败：" + describe(e), e);
        }

        int status = resp.statusCode();
        String text = resp.body() == null ? "" : resp.body();
        if (status >= 400) {
            JsonNode err = tryParse(text);
            String msg = err != null && err.has("error")
                    ? err.path("error").path("message").asText(text) : text;
            throw new IllegalStateException("调用视觉模型失败（HTTP " + status + "）：" + abbreviate(msg));
        }
        JsonNode root = tryParse(text);
        String content = root == null ? "" : root.path("choices").path(0).path("message").path("content").asText("");
        content = content == null ? "" : content.trim();
        content = stripFence(content);
        if (content.isBlank()) {
            throw new IllegalStateException("视觉模型没有返回识别文字（model=" + modelKey + "）");
        }

        List<String> paragraphs = new ArrayList<>();
        int total = 0;
        for (String line : content.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            paragraphs.add(t);
            total += t.length();
        }
        if (paragraphs.isEmpty()) {
            throw new IllegalStateException("视觉模型返回了空内容（model=" + modelKey + "）");
        }
        log.info("视觉模型直接识图完成 model={} 段落={} 字数={}", modelKey, paragraphs.size(), total);
        List<DocumentParser.ParsedPage> pages = List.of(
                new DocumentParser.ParsedPage(1, null, paragraphs));
        return new DocumentParser.ParsedDocument(pages, total);
    }

    private static String stripFence(String s) {
        if (!s.startsWith("```")) {
            return s;
        }
        int nl = s.indexOf('\n');
        if (nl < 0) {
            return s;
        }
        String body = s.substring(nl + 1);
        int end = body.lastIndexOf("```");
        if (end >= 0) {
            body = body.substring(0, end);
        }
        return body.trim();
    }

    private static JsonNode tryParse(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            return null;
        }
    }

    /** 连接失败时 getMessage() 常为 null（如 ConnectException），至少把异常类型带出来 */
    private static String describe(Throwable e) {
        String cls = e.getClass().getSimpleName();
        String msg = e.getMessage();
        return msg == null || msg.isBlank() ? cls : cls + "：" + msg;
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() <= 160 ? one : one.substring(0, 160) + "…";
    }
}
