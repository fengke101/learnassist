package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.AsrEndpointDTO;
import com.learnassist.service.AppConfigService;
import com.learnassist.support.doc.AsrEndpointHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统级配置里由界面维护的那几项。路径与前端 api/modules/misc.ts 对应。
 *
 * <p>目前只有 ASR 端点：{@link com.learnassist.support.doc.ExternalAsrParser} 每次解析时
 * 通过 {@link AsrEndpointHolder} 现读，所以保存后下一份音频就生效，不用重启。
 */
@Tag(name = "系统配置", description = "app_config 里可由界面维护的配置项")
@RestController
@RequestMapping("/api/config")
@RequiredArgsConstructor
public class ConfigController {

    private final AppConfigService appConfigService;

    @Operation(summary = "读取语音识别端点")
    @GetMapping("/asr-endpoint")
    public ApiResult<Map<String, Object>> getAsrEndpoint() {
        return ApiResult.ok(payload(appConfigService.getString(AsrEndpointHolder.CONFIG_KEY)));
    }

    @Operation(summary = "保存语音识别端点")
    @PutMapping("/asr-endpoint")
    public ApiResult<Map<String, Object>> saveAsrEndpoint(@RequestBody AsrEndpointDTO dto) {
        String endpoint = dto == null || dto.getEndpoint() == null ? "" : dto.getEndpoint().trim();

        // 留空是合法操作：清空后音频只保存不转写
        if (!endpoint.isEmpty()
                && !endpoint.startsWith("http://")
                && !endpoint.startsWith("https://")) {
            throw new BizException("端点需以 http:// 或 https:// 开头");
        }

        appConfigService.putString(AsrEndpointHolder.CONFIG_KEY, endpoint,
                "语音识别（ASR）外部端点，留空则音频只保存不转写");
        return ApiResult.ok(payload(endpoint));
    }

    /** 空串统一成 null，前端只判一次 */
    private Map<String, Object> payload(String endpoint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("endpoint", endpoint == null || endpoint.isBlank() ? null : endpoint);
        return m;
    }
}
