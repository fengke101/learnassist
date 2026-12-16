package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.entity.AiArtifact;
import com.learnassist.model.vo.ArtifactVO;
import com.learnassist.service.ArtifactService;
import com.learnassist.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * AI 生成的学习产物：查看与下载。
 *
 * <p>下载接口直接回字节流（不是 ApiResult），前端用 blob 接收；
 * 归属校验走登录用户，别人的产物一律 403。
 */
@Slf4j
@Tag(name = "AI 产物", description = "对话中生成的笔记、总结与练习卷")
@RestController
@RequestMapping("/api/artifacts")
@RequiredArgsConstructor
public class ArtifactController {

    private final ArtifactService artifactService;
    private final AuthService authService;

    @Operation(summary = "产物详情（含正文）")
    @GetMapping("/{id}")
    public ApiResult<ArtifactVO> get(@PathVariable Long id) {
        return ApiResult.ok(artifactService.detail(authService.currentUserId(), id));
    }

    @Operation(summary = "下载产物")
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        AiArtifact a = artifactService.requireOwned(authService.currentUserId(), id);
        String fmt = a.getFormat() == null || a.getFormat().isBlank()
                ? "md" : a.getFormat().toLowerCase();
        MediaType type = "txt".equals(fmt)
                ? new MediaType("text", "plain", StandardCharsets.UTF_8)
                : new MediaType("text", "markdown", StandardCharsets.UTF_8);
        String filename = safeName(a.getTitle()) + "." + fmt;
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        String body = a.getContent() == null ? "" : a.getContent();
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .body(body.getBytes(StandardCharsets.UTF_8));
    }

    /** 文件名里去掉路径分隔符与控制字符，避免响应头注入或非法文件名 */
    private String safeName(String title) {
        String s = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (s.isEmpty()) {
            s = "ai-file";
        }
        return s.length() > 80 ? s.substring(0, 80) : s;
    }
}
