package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.vo.DocumentVO;
import com.learnassist.model.dto.CreateDocumentDTO;
import com.learnassist.service.AuthService;
import com.learnassist.service.DocumentContentService;
import com.learnassist.service.DocumentFavoriteService;
import com.learnassist.service.DocumentService;
import com.learnassist.service.IngestService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文档只读接口。上传与解析链路待实现。
 */
@Tag(name = "文档", description = "文档库列表与详情（暂为只读）")
@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;
    private final DocumentFavoriteService favoriteService;
    private final DocumentContentService contentService;
    private final IngestService ingestService;
    private final AuthService authService;

    @Operation(summary = "文档分页列表")
    @GetMapping
    public ApiResult<Map<String, Object>> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String concept,
            @RequestParam(required = false, defaultValue = "updated") String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size) {

        // 前端搜索框传的是 keyword；兼容旧调用传 query
        String kw = (keyword != null && !keyword.isBlank()) ? keyword : query;
        var slice = documentService.list(authService.currentUserId(), kw, type, status,
                courseId, concept, sort, page, size);

        // 前端 PageResult 的形状：{ records, total, page, size }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("records", slice.records());
        body.put("total", slice.total());
        body.put("page", slice.page());
        body.put("size", slice.size());
        return ApiResult.ok(body);
    }

    @Operation(summary = "最近打开的文档")
    @GetMapping("/recent")
    public ApiResult<List<DocumentVO>> recent(@RequestParam(defaultValue = "6") int limit) {
        return ApiResult.ok(documentService.recent(authService.currentUserId(), limit));
    }

    @Operation(summary = "收藏文档")
    @PostMapping("/{id}/favorite")
    public ApiResult<Void> favorite(@PathVariable Long id) {
        favoriteService.favorite(authService.currentUserId(), id);
        return ApiResult.ok();
    }

    @Operation(summary = "取消收藏")
    @DeleteMapping("/{id}/favorite")
    public ApiResult<Void> unfavorite(@PathVariable Long id) {
        favoriteService.unfavorite(authService.currentUserId(), id);
        return ApiResult.ok();
    }

    @Operation(summary = "我的收藏（按收藏时间倒序）")
    @GetMapping("/favorites")
    public ApiResult<List<DocumentVO>> favorites() {
        return ApiResult.ok(favoriteService.favorites(authService.currentUserId()));
    }

    @Operation(summary = "文档详情")
    @GetMapping("/{id}")
    public ApiResult<DocumentVO> get(@PathVariable Long id) {
        return ApiResult.ok(documentService.get(authService.currentUserId(), id));
    }

    @Operation(summary = "原始文件（阅读器保真渲染用）")
    @GetMapping("/{id}/raw")
    public ResponseEntity<Resource> raw(@PathVariable Long id) {
        return documentService.raw(authService.currentUserId(), id);
    }

    @Operation(summary = "阅读器内容")
    @GetMapping("/{id}/content")
    public ApiResult<Map<String, Object>> content(@PathVariable Long id) {
        return ApiResult.ok(contentService.content(authService.currentUserId(), id));
    }

    @Operation(summary = "上传文档")
    @PostMapping(value = "/upload", consumes = "multipart/form-data")
    public ApiResult<DocumentVO> upload(@RequestPart("file") MultipartFile file,
                                        @RequestParam(required = false) Long courseId,
                                        @RequestParam(required = false) String transcript) {
        return ApiResult.ok(ingestService.upload(authService.currentUserId(), file, courseId, transcript));
    }

    @Operation(summary = "新建空白文档")
    @PostMapping
    public ApiResult<DocumentVO> create(@RequestBody CreateDocumentDTO dto) {
        return ApiResult.ok(ingestService.createBlank(authService.currentUserId(), dto.getTitle()));
    }

    @Operation(summary = "重新解析")
    @PostMapping("/{id}/parse")
    public ApiResult<Void> retryParse(@PathVariable Long id) {
        ingestService.retry(authService.currentUserId(), id);
        return ApiResult.ok();
    }

    @Operation(summary = "删除文档")
    @DeleteMapping("/{id}")
    public ApiResult<Void> remove(@PathVariable Long id) {
        ingestService.remove(authService.currentUserId(), id);
        return ApiResult.ok();
    }
}