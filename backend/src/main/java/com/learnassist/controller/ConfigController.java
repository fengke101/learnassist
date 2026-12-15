package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.AsrEndpointDTO;
import com.learnassist.service.AppConfigService;
import com.learnassist.support.ai.retrieve.VectorRetriever;
import com.learnassist.support.doc.AsrEndpointHolder;
import com.learnassist.support.doc.LocalModelDownloader;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final LocalModelDownloader localModelDownloader;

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

    /* ==================== 处理方式：本地模型 / 云端 API ==================== */

    /** app_config 里的键。值为 cloud 或 local，空时按 cloud 处理（老用户默认行为不变） */
    public static final String ASR_MODE_KEY = "ingest.asr-mode";

    @Operation(summary = "读取语音识别处理方式")
    @GetMapping("/asr-mode")
    public ApiResult<Map<String, Object>> getAsrMode() {
        String mode = appConfigService.getString(ASR_MODE_KEY);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", "local".equals(mode) ? "local" : "cloud");
        return ApiResult.ok(m);
    }

    @Operation(summary = "保存语音识别处理方式")
    @PutMapping("/asr-mode")
    public ApiResult<Map<String, Object>> saveAsrMode(@RequestBody Map<String, String> body) {
        String mode = body == null ? null : body.get("mode");
        if (!"local".equals(mode) && !"cloud".equals(mode)) {
            throw new BizException("处理方式只能是 local 或 cloud");
        }
        appConfigService.putString(ASR_MODE_KEY, mode,
                "语音识别处理方式：local 浏览器本地模型 / cloud 外部 ASR 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /* ==================== 本地模型权重：服务端一键下载 ==================== */

    @Operation(summary = "一键下载 Whisper 本地模型（约 40 MB）")
    @PostMapping("/local-models/whisper/download")
    public ApiResult<Map<String, Object>> downloadWhisper() {
        return ApiResult.ok(localModelDownloader.downloadWhisper());
    }

    @Operation(summary = "一键下载 MiniLM 句向量模型（约 23 MB）")
    @PostMapping("/local-models/minilm/download")
    public ApiResult<Map<String, Object>> downloadMinilm() {
        return ApiResult.ok(localModelDownloader.downloadMinilm());
    }

    /* ==================== 图片 OCR：本地模型 / 云端 API ==================== */

    /** app_config 里的键。值为 cloud 或 local，空时按 cloud 处理 */
    public static final String OCR_MODE_KEY = "ingest.ocr-mode";

    @Operation(summary = "读取图片 OCR 处理方式")
    @GetMapping("/ocr-mode")
    public ApiResult<Map<String, Object>> getOcrMode() {
        String mode = appConfigService.getString(OCR_MODE_KEY);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", "local".equals(mode) ? "local" : "cloud");
        return ApiResult.ok(m);
    }

    @Operation(summary = "保存图片 OCR 处理方式")
    @PutMapping("/ocr-mode")
    public ApiResult<Map<String, Object>> saveOcrMode(@RequestBody Map<String, String> body) {
        String mode = body == null ? null : body.get("mode");
        if (!"local".equals(mode) && !"cloud".equals(mode)) {
            throw new BizException("处理方式只能是 local 或 cloud");
        }
        appConfigService.putString(OCR_MODE_KEY, mode,
                "图片 OCR 处理方式：local 浏览器本地模型 / cloud 外部 OCR 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /* ==================== 向量检索：本地哈希 / 云端 EMBED 端点 ==================== */

    @Operation(summary = "读取向量检索处理方式")
    @GetMapping("/embedding-mode")
    public ApiResult<Map<String, Object>> getEmbeddingMode() {
        String mode = appConfigService.getString(VectorRetriever.MODE_KEY);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", "local".equals(mode) ? "local" : ("semantic".equals(mode) ? "semantic" : "cloud"));
        return ApiResult.ok(m);
    }

    @Operation(summary = "保存向量检索处理方式")
    @PutMapping("/embedding-mode")
    public ApiResult<Map<String, Object>> saveEmbeddingMode(@RequestBody Map<String, String> body) {
        String mode = body == null ? null : body.get("mode");
        if (!"local".equals(mode) && !"cloud".equals(mode) && !"semantic".equals(mode)) {
            throw new BizException("处理方式只能是 local、semantic 或 cloud");
        }
        appConfigService.putString(VectorRetriever.MODE_KEY, mode,
                "向量检索处理方式：local 本地哈希 / semantic 浏览器 MiniLM / cloud 外部 EMBED 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /** 空串统一成 null，前端只判一次 */
    private Map<String, Object> payload(String endpoint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("endpoint", endpoint == null || endpoint.isBlank() ? null : endpoint);
        return m;
    }
}
