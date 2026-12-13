package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.service.AuthService;
import com.learnassist.service.DataExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 学习数据导入导出。路径与前端 api/modules/misc.ts 对应。
 *
 * <p>导出是 POST 而不是 GET：它要读好几张表，且将来可能带「导哪些」的参数。
 * 返回体直接是 JSON，前端转成文件下载。
 */
@Tag(name = "数据导入导出", description = "打包当前用户的学习数据")
@RestController
@RequiredArgsConstructor
public class DataExportController {

    private final DataExportService dataExportService;
    private final AuthService authService;

    @Operation(summary = "各类数据条数")
    @GetMapping("/api/data/export/summary")
    public ApiResult<Map<String, Object>> summary() {
        return ApiResult.ok(dataExportService.summary(authService.currentUserId()));
    }

    @Operation(summary = "导出全部数据")
    @PostMapping("/api/data/export")
    public ApiResult<Map<String, Object>> export() {
        return ApiResult.ok(dataExportService.export(authService.currentUserId()));
    }
}
