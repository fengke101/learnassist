package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.service.AuthService;
import com.learnassist.service.StatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 学习统计。全部实时聚合，不维护统计表。
 */
@Tag(name = "统计", description = "概览与趋势")
@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;
    private final AuthService authService;

    @Operation(summary = "概览数字")
    @GetMapping("/overview")
    public ApiResult<Map<String, Object>> overview(
            @RequestParam(defaultValue = "30d") String range) {
        return ApiResult.ok(statsService.overview(authService.currentUserId(), range));
    }

    @Operation(summary = "理解度曲线：帮了之后真的学会了吗")
    @GetMapping("/understanding")
    public ApiResult<Map<String, Object>> understanding(
            @RequestParam(defaultValue = "30d") String range) {
        return ApiResult.ok(statsService.understanding(authService.currentUserId(), range));
    }

    @Operation(summary = "统计页完整数据")
    @GetMapping("/detail")
    public ApiResult<Map<String, Object>> detail(
            @RequestParam(defaultValue = "30d") String range) {
        return ApiResult.ok(statsService.detail(authService.currentUserId(), range));
    }
}