package com.learnassist.controller;

import com.learnassist.support.doc.LocalModelDownloader;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 本地模型权重的「透传」代理：服务端不落盘，直接把上游字节流给浏览器，
 * 由浏览器写进自己的 Cache Storage（多用户在线部署的本地模型下载通道）。
 *
 * <p>为什么不让浏览器直连 hf-mirror：307 重定向的 CORS 只允许 huggingface.co 源，
 * 浏览器直连被拦；服务端转发不受同源策略限制。
 * 路径：/api/local-models/proxy/{org}/{repo}/{file...}，只允许
 * {@link LocalModelDownloader#isKnownFile} 白名单里的模型文件。
 * 需要登录（Sa-Token 拦 /api/**）。
 */
@Slf4j
@Tag(name = "本地模型代理", description = "把模型字节透传给浏览器（不落服务端磁盘）")
@RestController
@RequestMapping("/api/local-models")
public class LocalModelProxyController {

    private static final String UPSTREAM = "https://hf-mirror.com/";
    private static final String MARKER = "/local-models/proxy/";

    /** hf-mirror 的 Caddy 反代在 HTTP/2 下回 502，强制 HTTP/1.1（同 LocalModelDownloader） */
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    @Operation(summary = "透传下载模型文件到浏览器（不落服务端磁盘）")
    @GetMapping("/proxy/**")
    public void proxy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String uri = request.getRequestURI();
        int idx = uri.indexOf(MARKER);
        String rest = idx >= 0 ? uri.substring(idx + MARKER.length()) : "";
        // rest = org/repo/file...（文件可能带子目录，如 onnx/encoder_model_quantized.onnx）
        String[] parts = rest.split("/", 3);
        if (parts.length < 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        String repo = parts[0] + "/" + parts[1];
        String file = parts[2];
        if (file.contains("..") || !LocalModelDownloader.isKnownFile(repo, file)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        String url = UPSTREAM + repo + "/resolve/main/" + file;
        HttpRequest upstreamReq = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(10))
                .GET()
                .build();
        HttpResponse<InputStream> upstream;
        try {
            upstream = http.send(upstreamReq, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            response.sendError(HttpServletResponse.SC_BAD_GATEWAY);
            return;
        } catch (Exception e) {
            log.warn("模型代理上游连接失败 {}：{}", file, e.getMessage());
            response.sendError(HttpServletResponse.SC_BAD_GATEWAY);
            return;
        }

        if (upstream.statusCode() != 200) {
            try (InputStream ignored = upstream.body()) {
                // drop
            }
            log.warn("模型代理上游返回 HTTP {}：{}/{}", upstream.statusCode(), repo, file);
            response.sendError(HttpServletResponse.SC_BAD_GATEWAY,
                    "上游返回 HTTP " + upstream.statusCode());
            return;
        }

        response.setContentType("application/octet-stream");
        upstream.headers().firstValueAsLong("content-length")
                .ifPresent(response::setContentLengthLong);
        try (InputStream in = upstream.body(); OutputStream out = response.getOutputStream()) {
            in.transferTo(out);
        }
    }
}
