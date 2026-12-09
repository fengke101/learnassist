package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.PresetPackage;
import com.learnassist.model.dto.PresetSaveDTO;
import com.learnassist.model.vo.PresetVO;
import com.learnassist.service.AuthService;
import com.learnassist.service.PresetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 对话预设。系统预设只读，用户可新建/修改/删除自己的，或把系统预设克隆一份再改。
 */
@Tag(name = "预设", description = "对话行为配置：帮助强度 + 请求参数")
@RestController
@RequestMapping("/api/presets")
@RequiredArgsConstructor
public class PresetController {

    private final PresetService presetService;
    private final AuthService authService;

    @Operation(summary = "预设列表（系统 + 我的）")
    @GetMapping
    public ApiResult<List<PresetVO>> list() {
        return ApiResult.ok(presetService.list(authService.currentUserId()));
    }

    @Operation(summary = "预设详情")
    @GetMapping("/{id}")
    public ApiResult<PresetVO> get(@PathVariable Long id) {
        return ApiResult.ok(presetService.get(id, authService.currentUserId()));
    }

    @Operation(summary = "新建预设")
    @PostMapping
    public ApiResult<PresetVO> create(@Valid @RequestBody PresetSaveDTO dto) {
        return ApiResult.ok(presetService.create(dto, authService.currentUserId()));
    }

    @Operation(summary = "修改预设（内置预设不可直接改）")
    @PutMapping("/{id}")
    public ApiResult<PresetVO> update(@PathVariable Long id,
                                      @Valid @RequestBody PresetSaveDTO dto) {
        return ApiResult.ok(presetService.update(id, dto, authService.currentUserId()));
    }

    @Operation(summary = "删除预设")
    @DeleteMapping("/{id}")
    public ApiResult<Void> remove(@PathVariable Long id) {
        presetService.remove(id, authService.currentUserId());
        return ApiResult.ok();
    }

    @Operation(summary = "克隆预设到我的")
    @PostMapping("/{id}/clone")
    public ApiResult<PresetVO> clone(@PathVariable Long id) {
        return ApiResult.ok(presetService.clone(id, authService.currentUserId()));
    }

    /* ==================== 创意工坊 ==================== */

    @Operation(summary = "工坊：已发布的预设包")
    @GetMapping("/market")
    public ApiResult<List<PresetVO>> market() {
        return ApiResult.ok(presetService.market(authService.currentUserId()));
    }

    @Operation(summary = "导出一个预设为可分享的包")
    @GetMapping("/{id}/export")
    public ApiResult<PresetPackage> export(@PathVariable Long id) {
        return ApiResult.ok(presetService.exportPackage(id, authService.currentUserId()));
    }

    @Operation(summary = "导入预设包")
    @PostMapping("/import")
    public ApiResult<PresetVO> importPackage(@RequestBody PresetPackage pkg) {
        return ApiResult.ok(presetService.importPackage(pkg, authService.currentUserId()));
    }

    @Operation(summary = "发布 / 取消发布到工坊")
    @PostMapping("/{id}/publish")
    public ApiResult<PresetVO> publish(@PathVariable Long id,
                                       @RequestParam(defaultValue = "true") boolean published) {
        return ApiResult.ok(presetService.publish(id, published, authService.currentUserId()));
    }
}
