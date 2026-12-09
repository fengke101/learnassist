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

    @Operation(summary = "导出学习数据（CSV）")
    @GetMapping("/export")
    public void export(@RequestParam(defaultValue = "30d") String range,
                       jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        Long uid = authService.currentUserId();
        var detail = statsService.detail(uid, range);
        var understanding = statsService.understanding(uid, range);

        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"learnassist-stats.csv\"");

        var out = response.getOutputStream();
        // UTF-8 BOM：不加的话 Excel 打开中文是乱码
        out.write(0xEF);
        out.write(0xBB);
        out.write(0xBF);

        var sb = new StringBuilder();
        sb.append("日期,求助次数,独立完成率(%),干预次数,独立复现率(%),资料数\n");

        // 把趋势与理解度按日期对齐
        var understandByDate = new java.util.HashMap<String, java.util.Map<String, Object>>();
        for (Object p : (java.util.List<?>) understanding.get("points")) {
            var m = (java.util.Map<?, ?>) p;
            understandByDate.put(String.valueOf(m.get("date")), (java.util.Map<String, Object>) m);
        }

        for (Object p : (java.util.List<?>) detail.get("trend")) {
            var m = (java.util.Map<?, ?>) p;
            String date = String.valueOf(m.get("date"));
            var u = understandByDate.get(date);
            sb.append(date).append(',')
              .append(m.get("helpCount")).append(',')
              .append(m.get("independentRate")).append(',')
              .append(u == null ? 0 : u.get("total")).append(',')
              .append(u == null ? 0 : u.get("resolvedRate")).append(',')
              .append(u == null ? 0 : u.get("resolved"))
              .append('\n');
        }

        out.write(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        out.flush();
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