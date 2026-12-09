package com.learnassist.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.result.ApiResult;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.service.AuthService;
import com.learnassist.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 复习队列。出题与作答待实现。
 */
@Tag(name = "复习", description = "待复习队列（暂为只读）")
@RestController
@RequestMapping("/api/review")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewItemMapper reviewItemMapper;
    private final ReviewService reviewService;
    private final AuthService authService;

    @Operation(summary = "待复习队列")
    @GetMapping("/queue")
    public ApiResult<List<Map<String, Object>>> queue(
            @RequestParam(required = false, defaultValue = "mastery") String sort) {

        var q = Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, authService.currentUserId());

        // 前端下拉：mastery / interval / subject
        if ("interval".equals(sort)) {
            q.orderByAsc(ReviewItem::getReviewCount);
        } else if ("subject".equals(sort)) {
            q.orderByAsc(ReviewItem::getSubject);
        } else {
            q.orderByAsc(ReviewItem::getMastery);
        }

        List<ReviewItem> items = reviewItemMapper.selectList(q);

        // 字段对齐前端 ReviewItem：{ id, name, subject, reviewCount, mastery, dueLabel }
        List<Map<String, Object>> out = items.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("name", r.getName());
            m.put("subject", r.getSubject());
            m.put("reviewCount", r.getReviewCount());
            m.put("mastery", r.getMastery());
            m.put("dueLabel", r.getDueAt() == null ? null : r.getDueAt().toString());
            return m;
        }).toList();

        return ApiResult.ok(out);
    }

    @Operation(summary = "取题目")
    @GetMapping("/items/{itemId}/question")
    public ApiResult<Map<String, Object>> question(@PathVariable Long itemId) {
        return ApiResult.ok(reviewService.question(authService.currentUserId(), itemId));
    }

    @Operation(summary = "提交答案")
    @PostMapping("/items/{itemId}/answer")
    public ApiResult<Map<String, Object>> answer(@PathVariable Long itemId,
                                                 @RequestBody Map<String, Object> body) {
        String chosen = body.get("chosenKey") == null ? null : String.valueOf(body.get("chosenKey"));
        return ApiResult.ok(reviewService.answer(authService.currentUserId(), itemId, chosen));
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
}