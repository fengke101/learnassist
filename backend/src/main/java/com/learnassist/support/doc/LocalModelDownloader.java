package com.learnassist.support.doc;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 浏览器端本地模型的权重下载器（服务端发起）。
 *
 * <p>为什么要服务端下：浏览器直连 hf-mirror 被 CORS 拦住（307 只允许 huggingface.co 源），
 * 而服务端不受同源策略限制，下载完直接落到同源 {@code frontend/public/models/}，
 * 之后所有浏览器都从同源读，且不依赖用户手动跑 scripts/fetch-models.sh。
 */
@Slf4j
@Component
public class LocalModelDownloader {

    private static final String MIRROR = "https://hf-mirror.com/";
    private static final String WHISPER_REPO = "Xenova/whisper-tiny";
    private static final List<String> WHISPER_FILES = List.of(
            "config.json",
            "tokenizer.json",
            "tokenizer_config.json",
            "generation_config.json",
            "preprocessor_config.json",
            "onnx/encoder_model_quantized.onnx",
            "onnx/decoder_model_merged_quantized.onnx");

    private static final String MINILM_REPO = "Xenova/all-MiniLM-L6-v2";
    private static final List<String> MINILM_FILES = List.of(
            "config.json",
            "tokenizer.json",
            "tokenizer_config.json",
            "onnx/model_quantized.onnx");

    private final HttpClient http = HttpClient.newBuilder()
            // hf-mirror 的 Caddy 反代在 HTTP/2 下会回 502，强制走 HTTP/1.1
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private final Path root;

    public LocalModelDownloader(
            @Value("${learnassist.local-models.dir:./data/models}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    /** 允许浏览器端代理下载的文件白名单（防 SSRF / 任意路径） */
    public static boolean isKnownFile(String repo, String file) {
        if (file == null || repo == null) {
            return false;
        }
        if (WHISPER_REPO.equals(repo)) {
            return WHISPER_FILES.contains(file);
        }
        if (MINILM_REPO.equals(repo)) {
            return MINILM_FILES.contains(file);
        }
        return false;
    }

    public Map<String, Object> downloadWhisper() {
        return download(WHISPER_REPO, WHISPER_FILES);
    }

    public Map<String, Object> downloadMinilm() {
        return download(MINILM_REPO, MINILM_FILES);
    }

    private Map<String, Object> download(String repo, List<String> files) {
        List<String> downloaded = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (String f : files) {
            Path target = root.resolve(repo).resolve(f);
            try {
                if (Files.exists(target) && Files.size(target) > 0) {
                    skipped.add(f);
                    continue;
                }
                Files.createDirectories(target.getParent());
                Path part = target.resolveSibling(target.getFileName() + ".part");
                String url = MIRROR + repo + "/resolve/main/" + f;
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofMinutes(10))
                        .GET()
                        .build();
                HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) {
                    throw new IllegalStateException("下载 " + f + " 失败：HTTP " + resp.statusCode());
                }
                try (InputStream in = resp.body()) {
                    Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                downloaded.add(f);
                log.info("本地模型文件已下载 {} -> {}", f, target);
            } catch (Exception e) {
                throw new IllegalStateException("下载 " + f + " 失败：" + e.getMessage(), e);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dir", root.toString());
        out.put("downloaded", downloaded);
        out.put("skipped", skipped);
        return out;
    }
}
