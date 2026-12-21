package com.learnassist.support.doc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 靠外部服务完成的解析器（OCR / ASR）的公共骨架。
 *
 * <p>端点有两种来源：启动期固定读 yml（{@code learnassist.ingest.ocr-endpoint}），
 * 或运行时读数据库（ASR 端点由设置页写入 app_config）。两者都用 {@link Supplier}
 * 表达，固定值只是「每次都返回同一个串」的特例，子类不必关心区别。
 * 约定是：POST 原始文件字节，返回 {@code {"pages":[{"pageNo":1,"paragraphs":["..."]}]}}。
 * 用 JDK 自带的 HttpClient，不引额外 HTTP 库。
 *
 * <p>端点没配时抛带中文说明的异常。ParseWorker 会把它写进 error_message，
 * 用户能直接看到「未配置 OCR 端点」；上传与原始文件保存不受影响，
 * 配上端点后点「重新解析」即可。
 */
public abstract class ExternalDocumentParser implements DocumentParser {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 音频转写可能很慢，请求给足时间；连接本身很短 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    private final String kind;
    private final Supplier<String> endpoint;
    /** 端点该去哪儿配，只用于报错文案 */
    private final String configHint;

    /** 固定端点：启动期从 yml 读到的值 */
    protected ExternalDocumentParser(String kind, String endpoint, String configHint) {
        this(kind, () -> endpoint, configHint);
    }

    /** 运行时端点：每次解析问一次来源，改配置不必重启 */
    protected ExternalDocumentParser(String kind, Supplier<String> endpoint, String configHint) {
        this.kind = kind;
        this.endpoint = endpoint;
        this.configHint = configHint;
    }

    @Override
    public ParsedDocument parse(Path file) throws Exception {
        return parse(file, null);
    }

    /**
     * 带用户上下文的解析：端点可能按用户存（ASR），子类覆盖 {@link #endpointFor(Long)}。
     */
    @Override
    public ParsedDocument parse(Path file, Long userId) throws Exception {
        String configured = endpointFor(userId);
        String url = configured == null ? "" : configured.trim();
        if (url.isEmpty()) {
            throw new IllegalStateException("未配置 " + kind + " 端点，请在 " + configHint
                    + " 中填写后重新解析");
        }

        HttpResponse<String> response = post(url, file, apiKeyFor(userId));
        String body = response.body() == null ? "" : response.body();

        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new IllegalStateException(kind + " 端点返回 HTTP " + status + "：" + abbreviate(body));
        }

        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException(kind + " 端点返回的不是合法 JSON：" + abbreviate(body), e);
        }

        List<ParsedPage> pages = new ArrayList<>();
        int total = 0;

        JsonNode pagesNode = root == null ? null : root.path("pages");
        JsonNode segmentsNode = root == null ? null : root.path("segments");

        if (pagesNode != null && pagesNode.isArray()) {
            for (int i = 0; i < pagesNode.size(); i++) {
                JsonNode pageNode = pagesNode.get(i);
                int pageNo = pageNode.path("pageNo").asInt(i + 1);

                List<String> paragraphs = new ArrayList<>();
                for (JsonNode para : pageNode.path("paragraphs")) {
                    String text = para.asText("").trim();
                    if (!text.isEmpty()) {
                        paragraphs.add(text);
                        total += text.length();
                    }
                }
                pages.add(new ParsedPage(pageNo, null, paragraphs,
                        timeMs(pageNode, "startMs", "start"), timeMs(pageNode, "endMs", "end")));
            }
        } else if (segmentsNode != null && segmentsNode.isArray()) {
            // ASR 端点也可以直接返回分段：{"segments":[{"start":0.0,"end":1.2,"text":"..."}]}
            // OpenAI Whisper API 风格的 start/end 是秒；也可写本项目约定的 startMs/endMs（毫秒）。
            int pageNo = 1;
            for (JsonNode seg : segmentsNode) {
                String text = seg.path("text").asText("").trim();
                if (text.isEmpty()) {
                    continue;
                }
                pages.add(new ParsedPage(pageNo++, null, List.of(text),
                        timeMs(seg, "startMs", "start"), timeMs(seg, "endMs", "end")));
                total += text.length();
            }
        } else {
            throw new IllegalStateException(kind + " 端点返回缺少 pages 或 segments 数组：" + abbreviate(body));
        }
        return new ParsedDocument(pages, total);
    }

    /** 取时间字段：优先毫秒（startMs/endMs），否则按秒（start/end）换算 */
    private Integer timeMs(JsonNode node, String msKey, String secKey) {
        if (node == null) {
            return null;
        }
        JsonNode ms = node.get(msKey);
        if (ms != null && ms.isNumber()) {
            return (int) Math.round(ms.asDouble());
        }
        JsonNode sec = node.get(secKey);
        if (sec != null && sec.isNumber()) {
            return (int) Math.round(sec.asDouble() * 1000);
        }
        return null;
    }

    /** 端点来源：默认是构造时传入的 Supplier；子类可按用户覆盖 */
    protected String endpointFor(Long userId) {
        return endpoint.get();
    }

    /**
     * 调用外部端点时的可选鉴权 Key（来自所选模型配置端点）。
     * 有值时带 Authorization: Bearer <key>；自建的解析服务忽略该头即可。
     */
    protected String apiKeyFor(Long userId) {
        return null;
    }

    private HttpResponse<String> post(String url, Path file, String apiKey) {
        HttpRequest request;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/octet-stream");
            if (apiKey != null && !apiKey.isBlank()) {
                builder.header("Authorization", "Bearer " + apiKey.trim());
            }
            request = builder.POST(HttpRequest.BodyPublishers.ofFile(file)).build();
        } catch (Exception e) {
            throw new IllegalStateException(kind + " 端点地址无效（" + url + "）：" + e.getMessage(), e);
        }

        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(kind + " 请求被中断", e);
        } catch (IOException e) {
            // ConnectException 这类异常的 message 常常是 null，只写 getMessage 会得到「失败：null」
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new IllegalStateException("调用 " + kind + " 端点失败：" + detail, e);
        }
    }

    /** 响应体可能很长，截断后再拼进错误消息（error_message 只留 200 字） */
    private String abbreviate(String body) {
        String flat = body.replaceAll("\\s+", " ").trim();
        return flat.length() <= 120 ? flat : flat.substring(0, 120) + "…";
    }
}
