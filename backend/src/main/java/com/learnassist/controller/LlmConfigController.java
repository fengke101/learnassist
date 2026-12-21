package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.ListModelsDTO;
import com.learnassist.model.dto.LlmConfigSaveDTO;
import com.learnassist.model.dto.TestDraftDTO;
import com.learnassist.model.vo.ConnectionTestVO;
import com.learnassist.model.vo.LlmConfigVO;
import com.learnassist.model.vo.ProviderPresetVO;
import com.learnassist.model.vo.RemoteModelVO;
import com.learnassist.service.LlmConfigService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 模型配置接口。路径与前端 api/modules/llmConfig.ts 一一对应。
 */
@Tag(name = "模型配置", description = "用户自带 Key 的模型接入配置")
@RestController
@RequestMapping("/api/llm-configs")
@RequiredArgsConstructor
public class LlmConfigController {

    private final LlmConfigService service;
    private final com.learnassist.service.AuthService authService;

    @Operation(summary = "已配置的模型列表")
    @GetMapping
    public ApiResult<List<LlmConfigVO>> list() {
        return ApiResult.ok(service.list(authService.currentUserId()));
    }

    @Operation(summary = "厂商预设")
    @GetMapping("/presets")
    public ApiResult<List<ProviderPresetVO>> presets() {
        return ApiResult.ok(service.presets());
    }

    @Operation(summary = "新建配置")
    @PostMapping
    public ApiResult<LlmConfigVO> create(@Valid @RequestBody LlmConfigSaveDTO dto) {
        return ApiResult.ok(service.save(dto, null, authService.currentUserId()));
    }

    @Operation(summary = "更新配置")
    @PutMapping("/{id}")
    public ApiResult<LlmConfigVO> update(@PathVariable Long id,
                                         @Valid @RequestBody LlmConfigSaveDTO dto) {
        return ApiResult.ok(service.save(dto, id, authService.currentUserId()));
    }

    @Operation(summary = "删除配置")
    @DeleteMapping("/{id}")
    public ApiResult<Void> remove(@PathVariable Long id) {
        service.remove(id, authService.currentUserId());
        return ApiResult.ok();
    }

    @Operation(summary = "读取已保存的 API Key（编辑回填，仅本人）")
    @PostMapping("/{id}/api-key")
    public ApiResult<Map<String, String>> apiKey(@PathVariable Long id) {
        return ApiResult.ok(Map.of("apiKey", service.apiKey(id, authService.currentUserId())));
    }

    @Operation(summary = "测试已保存的配置")
    @PostMapping("/{id}/test")
    public ApiResult<ConnectionTestVO> test(@PathVariable Long id) {
        return ApiResult.ok(service.test(id, authService.currentUserId()));
    }

    @Operation(summary = "拉取厂商可用模型")
    @PostMapping("/models")
    public ApiResult<List<RemoteModelVO>> listModels(@Valid @RequestBody ListModelsDTO dto) {
        return ApiResult.ok(service.listModels(dto));
    }

    @Operation(summary = "用未保存的表单测试连接")
    @PostMapping("/test-draft")
    public ApiResult<ConnectionTestVO> testDraft(@Valid @RequestBody TestDraftDTO dto) {
        return ApiResult.ok(service.testDraft(dto));
    }
}