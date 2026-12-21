package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.AsrEndpointDTO;
import com.learnassist.service.AppConfigService;
import com.learnassist.service.AuthService;
import com.learnassist.support.ai.retrieve.VectorRetriever;
import com.learnassist.support.doc.AsrEndpointHolder;
import com.learnassist.support.doc.LocalModelDownloader;
import com.learnassist.support.llm.CloudEndpointPicker;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配置里由界面维护的那几项。路径与前端 api/modules/misc.ts 对应。
 *
 * <p>全部**按当前登录用户**读写（user_config 覆盖，未设过回退 app_config 的全局默认）——
 * 多用户在线部署时，一个用户切换本地模型/填 ASR 端点不会影响别人。
 * 解析器（{@link com.learnassist.support.doc.ExternalAsrParser}）按文档所属用户取端点，保存后立即生效。
 */
@Tag(name = "配置", description = "按用户维护的处理方式与本地模型设置")
@RestController
@RequestMapping("/api/config")
@RequiredArgsConstructor
public class ConfigController {

    private final AppConfigService appConfigService;
    private final AuthService authService;
    private final LocalModelDownloader localModelDownloader;
    private final CloudEndpointPicker cloudEndpointPicker;

    @Operation(summary = "读取语音识别端点")
    @GetMapping("/asr-endpoint")
    public ApiResult<Map<String, Object>> getAsrEndpoint() {
        return ApiResult.ok(payload(appConfigService.getString(
                AsrEndpointHolder.CONFIG_KEY, authService.currentUserId())));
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

        appConfigService.putString(AsrEndpointHolder.CONFIG_KEY, authService.currentUserId(), endpoint,
                "语音识别（ASR）外部端点，留空则音频只保存不转写");
        return ApiResult.ok(payload(endpoint));
    }

    /* ==================== 处理方式：本地模型 / 云端 API ==================== */

    /** app_config 里的键。值为 cloud 或 local，空时按 cloud 处理（老用户默认行为不变） */
    public static final String ASR_MODE_KEY = "ingest.asr-mode";

    @Operation(summary = "读取语音识别处理方式")
    @GetMapping("/asr-mode")
    public ApiResult<Map<String, Object>> getAsrMode() {
        String mode = appConfigService.getString(ASR_MODE_KEY, authService.currentUserId());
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
        appConfigService.putString(ASR_MODE_KEY, authService.currentUserId(), mode,
                "语音识别处理方式：local 浏览器本地模型 / cloud 外部 ASR 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /* ==================== 本地模型权重：投递方式 + 服务端一键下载 ==================== */

    /**
     * 模型从哪来：server = 下到服务端 data/models 由 /models/** 提供（单机）；
     * client = 各浏览器自己下载进 Cache Storage（多用户在线，服务端不落盘）。
     */
    @Value("${learnassist.local-models.delivery:client}")
    private String localModelDelivery;

    private boolean serverDelivery() {
        return "server".equalsIgnoreCase(localModelDelivery);
    }

    private void requireServerDelivery() {
        if (!serverDelivery()) {
            throw new BizException(ErrorCode.FORBIDDEN,
                    "当前是在线部署：本地模型由各自浏览器缓存，请在设置页点「下载到浏览器缓存」");
        }
    }

    @Operation(summary = "本地模型投递方式：server 服务端磁盘 / client 浏览器缓存")
    @GetMapping("/local-models/delivery")
    public ApiResult<Map<String, Object>> delivery() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("delivery", serverDelivery() ? "server" : "client");
        return ApiResult.ok(m);
    }

    @Operation(summary = "一键下载 Whisper 本地模型（约 40 MB，仅单机部署）")
    @PostMapping("/local-models/whisper/download")
    public ApiResult<Map<String, Object>> downloadWhisper() {
        requireServerDelivery();
        return ApiResult.ok(localModelDownloader.downloadWhisper());
    }

    @Operation(summary = "一键下载 MiniLM 句向量模型（约 23 MB，仅单机部署）")
    @PostMapping("/local-models/minilm/download")
    public ApiResult<Map<String, Object>> downloadMinilm() {
        requireServerDelivery();
        return ApiResult.ok(localModelDownloader.downloadMinilm());
    }

    /* ==================== 图片 OCR：本地模型 / 云端 API ==================== */

    /** app_config 里的键。值为 cloud 或 local，空时按 cloud 处理 */
    public static final String OCR_MODE_KEY = "ingest.ocr-mode";

    @Operation(summary = "读取图片 OCR 处理方式")
    @GetMapping("/ocr-mode")
    public ApiResult<Map<String, Object>> getOcrMode() {
        String mode = appConfigService.getString(OCR_MODE_KEY, authService.currentUserId());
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
        appConfigService.putString(OCR_MODE_KEY, authService.currentUserId(), mode,
                "图片 OCR 处理方式：local 浏览器本地模型 / cloud 外部 OCR 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /* ==================== 向量检索：本地哈希 / 云端 EMBED 端点 ==================== */

    @Operation(summary = "读取向量检索处理方式")
    @GetMapping("/embedding-mode")
    public ApiResult<Map<String, Object>> getEmbeddingMode() {
        String mode = appConfigService.getString(VectorRetriever.MODE_KEY, authService.currentUserId());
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
        appConfigService.putString(VectorRetriever.MODE_KEY, authService.currentUserId(), mode,
                "向量检索处理方式：local 本地哈希 / semantic 浏览器 MiniLM / cloud 外部 EMBED 端点");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        return ApiResult.ok(m);
    }

    /* ==================== 云端模式选用的模型配置（ASR / OCR / EMBED） ==================== */

    /**
     * 云端模式直接选「模型配置」里已经配好的端点，不再单独填 URL。
     * 返回各类型当前选中的配置 id（null = 没选，用默认/第一套）。
     */
    @Operation(summary = "读取云端模式选用的模型配置")
    @GetMapping("/cloud-selection")
    public ApiResult<Map<String, Object>> getCloudSelection() {
        Long userId = authService.currentUserId();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("asrConfigId", cloudEndpointPicker.selectedId(userId, CloudEndpointPicker.SCOPE_ASR));
        m.put("ocrConfigId", cloudEndpointPicker.selectedId(userId, CloudEndpointPicker.SCOPE_OCR));
        m.put("embedConfigId", cloudEndpointPicker.selectedId(userId, CloudEndpointPicker.SCOPE_EMBED));
        return ApiResult.ok(m);
    }

    @Operation(summary = "保存云端模式选用的模型配置")
    @PutMapping("/cloud-selection")
    public ApiResult<Map<String, Object>> saveCloudSelection(@RequestBody Map<String, Object> body) {
        Long userId = authService.currentUserId();
        String scope = body == null || body.get("scope") == null
                ? "" : String.valueOf(body.get("scope")).trim().toUpperCase();
        if (!CloudEndpointPicker.supported(scope)) {
            throw new BizException("scope 只能是 ASR / OCR / EMBED");
        }
        Long configId = null;
        Object raw = body == null ? null : body.get("configId");
        if (raw != null && !String.valueOf(raw).isBlank() && !"null".equalsIgnoreCase(String.valueOf(raw))) {
            try {
                configId = Long.valueOf(String.valueOf(raw).trim());
            } catch (NumberFormatException e) {
                throw new BizException("configId 不合法");
            }
        }
        cloudEndpointPicker.select(userId, scope, configId);
        return getCloudSelection();
    }

    /** 空串统一成 null，前端只判一次 */
    private Map<String, Object> payload(String endpoint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("endpoint", endpoint == null || endpoint.isBlank() ? null : endpoint);
        return m;
    }
}
