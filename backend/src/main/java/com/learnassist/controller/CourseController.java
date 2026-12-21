package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.service.AuthService;
import com.learnassist.service.CourseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 课程接口：课程 = 资料组（文档）+ 对话组（对话）+ 题库（复习项/题目）。
 * 复习页按课程筛选，题库由课程资料 AI 动态生成。
 */
@Tag(name = "课程", description = "课程（资料组 + 对话组 + 题库）与按课程复习")
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;
    private final AuthService authService;

    @Operation(summary = "课程列表（含资料/对话/题库统计）")
    @GetMapping
    public ApiResult<List<Map<String, Object>>> list() {
        return ApiResult.ok(courseService.list(authService.currentUserId()));
    }

    @Operation(summary = "新建课程")
    @PostMapping
    public ApiResult<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        return ApiResult.ok(courseService.create(uid, str(body, "name"), str(body, "color")));
    }

    @Operation(summary = "导入/创建课程（顶栏「导入课程」用）")
    @PostMapping("/import")
    public ApiResult<Map<String, Object>> importCourse(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        return ApiResult.ok(courseService.create(uid, str(body, "name"), str(body, "color")));
    }

    @Operation(summary = "课程详情：资料组 / 对话组 / 题库 / 候选")
    @GetMapping("/{id}")
    public ApiResult<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResult.ok(courseService.detail(authService.currentUserId(), id));
    }

    @Operation(summary = "修改课程名称/颜色")
    @PutMapping("/{id}")
    public ApiResult<Map<String, Object>> update(@PathVariable Long id,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        String name = body != null && body.containsKey("name") ? str(body, "name") : null;
        String color = body != null && body.containsKey("color") ? str(body, "color") : null;
        return ApiResult.ok(courseService.update(uid, id, name, color));
    }

    @Operation(summary = "删除课程（资料/对话/题库转为未归课程，不删除数据）")
    @DeleteMapping("/{id}")
    public ApiResult<Void> remove(@PathVariable Long id) {
        courseService.remove(authService.currentUserId(), id);
        return ApiResult.ok();
    }

    @Operation(summary = "把文档加入课程资料组")
    @PostMapping("/{id}/documents")
    public ApiResult<Map<String, Object>> attachDocument(@PathVariable Long id,
                                                         @RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        Long docId = longVal(body, "documentId");
        if (docId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少 documentId");
        }
        courseService.attachDocument(uid, id, docId);
        return ApiResult.ok(Map.of("courseId", id, "documentId", docId));
    }

    @Operation(summary = "把文档移出课程资料组")
    @DeleteMapping("/{id}/documents/{documentId}")
    public ApiResult<Void> detachDocument(@PathVariable Long id, @PathVariable Long documentId) {
        courseService.detachDocument(authService.currentUserId(), id, documentId);
        return ApiResult.ok();
    }

    @Operation(summary = "把对话加入课程对话组")
    @PostMapping("/{id}/conversations")
    public ApiResult<Map<String, Object>> attachConversation(@PathVariable Long id,
                                                             @RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        Long convId = longVal(body, "conversationId");
        if (convId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少 conversationId");
        }
        courseService.attachConversation(uid, id, convId);
        return ApiResult.ok(Map.of("courseId", id, "conversationId", convId));
    }

    @Operation(summary = "把对话移出课程对话组")
    @DeleteMapping("/{id}/conversations/{conversationId}")
    public ApiResult<Void> detachConversation(@PathVariable Long id, @PathVariable Long conversationId) {
        courseService.detachConversation(authService.currentUserId(), id, conversationId);
        return ApiResult.ok();
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return String.valueOf(body.get(key));
    }

    private static Long longVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        Object v = body.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少或错误的 " + key);
        }
    }
}
