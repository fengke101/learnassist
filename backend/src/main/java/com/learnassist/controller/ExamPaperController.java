package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.entity.ExamPaper;
import com.learnassist.service.AuthService;
import com.learnassist.service.ExamPaperService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 出卷：按课程资料生成试卷（可选参考试卷模仿其题型/难度/风格），查看/下载/删除。
 */
@Tag(name = "出卷", description = "按课程资料出卷（可选参考试卷）；支持单选/多选/判断/填空/简答")
@RestController
@RequestMapping("/api/exam-papers")
@RequiredArgsConstructor
public class ExamPaperController {

    private final ExamPaperService examPaperService;
    private final AuthService authService;

    @Operation(summary = "我的试卷列表")
    @GetMapping
    public ApiResult<List<Map<String, Object>>> list() {
        return ApiResult.ok(examPaperService.list(authService.currentUserId()));
    }

    @Operation(summary = "解析参考试卷文件（pdf/docx/doc/pptx/txt/md）为文本")
    @PostMapping(value = "/reference/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResult<Map<String, Object>> parseReference(@RequestPart("file") MultipartFile file) {
        return ApiResult.ok(examPaperService.parseReference(file));
    }

    @Operation(summary = "生成试卷")
    @PostMapping("/generate")
    public ApiResult<Map<String, Object>> generate(@RequestBody(required = false) Map<String, Object> body) {
        return ApiResult.ok(examPaperService.generate(authService.currentUserId(), body));
    }

    @Operation(summary = "试卷详情（含试卷正文与答案解析）")
    @GetMapping("/{id}")
    public ApiResult<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResult.ok(examPaperService.detail(authService.currentUserId(), id));
    }

    @Operation(summary = "删除试卷")
    @DeleteMapping("/{id}")
    public ApiResult<Void> remove(@PathVariable Long id) {
        examPaperService.remove(authService.currentUserId(), id);
        return ApiResult.ok();
    }

    @Operation(summary = "下载试卷 / 答案解析（Markdown；part=paper 默认，part=answer）")
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(@PathVariable Long id,
                                           @RequestParam(required = false, defaultValue = "paper") String part) {
        ExamPaper p = examPaperService.requireOwned(authService.currentUserId(), id);
        boolean answer = "answer".equalsIgnoreCase(part) || "answers".equalsIgnoreCase(part);
        String body = answer ? p.getAnswerContent() : p.getContent();
        String suffix = answer ? "-参考答案" : "";
        String filename = safeName(p.getTitle()) + suffix + ".md";
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "markdown", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .body((body == null ? "" : body).getBytes(StandardCharsets.UTF_8));
    }

    private String safeName(String title) {
        String s = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        if (s.isEmpty()) {
            s = "exam-paper";
        }
        return s.length() > 80 ? s.substring(0, 80) : s;
    }
}
