package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.service.AuthService;
import com.learnassist.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 复习队列（按课程）：取题 / 换一题 / 判题 / 按课程资料生成复习题 / 移除复习项。
 */
@Tag(name = "复习", description = "按课程复习：带来源的队列、AI 按资料动态出题、换一题、判题")
@RestController
@RequestMapping("/api/review")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;
    private final AuthService authService;

    @Operation(summary = "待复习队列（可按课程筛选；courseId=0 为未归类）")
    @GetMapping("/queue")
    public ApiResult<List<Map<String, Object>>> queue(
            @RequestParam(required = false, defaultValue = "mastery") String sort,
            @RequestParam(required = false) Long courseId) {
        return ApiResult.ok(reviewService.queue(authService.currentUserId(), sort, courseId));
    }

    @Operation(summary = "取题目（优先模型生成的题；旧固定题会按资料重新生成）")
    @GetMapping("/items/{itemId}/question")
    public ApiResult<Map<String, Object>> question(@PathVariable Long itemId) {
        return ApiResult.ok(reviewService.question(authService.currentUserId(), itemId));
    }

    @Operation(summary = "换一题（按关联资料重新生成一道）")
    @PostMapping("/items/{itemId}/question/regenerate")
    public ApiResult<Map<String, Object>> regenerateQuestion(@PathVariable Long itemId) {
        return ApiResult.ok(reviewService.regenerateQuestion(authService.currentUserId(), itemId));
    }

    @Operation(summary = "提交答案（可带 questionId 指定判哪道题）")
    @PostMapping("/items/{itemId}/answer")
    public ApiResult<Map<String, Object>> answer(@PathVariable Long itemId,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        String chosen = body == null || body.get("chosenKey") == null ? null : String.valueOf(body.get("chosenKey"));
        String answerText = body == null || body.get("answerText") == null ? null : String.valueOf(body.get("answerText"));
        Long questionId = longVal(body, "questionId");
        return ApiResult.ok(reviewService.answer(
                authService.currentUserId(), itemId, chosen, answerText, questionId));
    }

    @Operation(summary = "按课程资料 AI 生成复习题（写入课程题库）")
    @PostMapping("/generate")
    public ApiResult<Map<String, Object>> generate(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = authService.currentUserId();
        Long courseId = longVal(body, "courseId");
        if (courseId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少 courseId：请先选择一门课程");
        }
        Integer count = intVal(body, "count");
        List<String> types = null;
        if (body != null && body.get("types") instanceof List<?> raw) {
            types = raw.stream().map(String::valueOf).toList();
        }
        return ApiResult.ok(reviewService.generate(uid, courseId, count, types));
    }

    @Operation(summary = "移除一个复习项及其题目")
    @DeleteMapping("/items/{itemId}")
    public ApiResult<Void> removeItem(@PathVariable Long itemId) {
        reviewService.removeItem(authService.currentUserId(), itemId);
        return ApiResult.ok();
    }

    @Operation(summary = "开始一轮复习")
    @PostMapping("/start")
    @SuppressWarnings("unchecked")
    public ApiResult<Map<String, Object>> start(@RequestBody(required = false) Map<String, Object> body) {
        List<Long> ids = null;
        if (body != null && body.get("itemIds") instanceof List<?> raw) {
            ids = raw.stream().map(v -> Long.valueOf(String.valueOf(v))).toList();
        }
        return ApiResult.ok(reviewService.start(authService.currentUserId(), ids));
    }

    private static Long longVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        Object v = body.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少或错误的 " + key);
        }
    }

    private static Integer intVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        Object v = body.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
