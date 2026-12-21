package com.learnassist.support.doc;

import com.learnassist.support.llm.CloudEndpointPicker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 图片 OCR。本地没有可用的 OCR 引擎，走外部服务，不做「假装能识别」的兜底。
 *
 * <p>端点优先取设置页云端模式选中的那套模型配置（llm_endpoint，scope=OCR）的 Base URL；
 * 没配时兼容 application.yml 的 learnassist.ingest.ocr-endpoint。
 */
@Component
public class ExternalOcrParser extends ExternalDocumentParser {

    private final String ymlEndpoint;
    private final CloudEndpointPicker cloudPicker;

    public ExternalOcrParser(@Value("${learnassist.ingest.ocr-endpoint:}") String endpoint,
                             CloudEndpointPicker cloudPicker) {
        super("OCR", endpoint, "模型配置中用途为「识图」的端点（设置页·图片文字识别里选择）");
        this.ymlEndpoint = endpoint == null ? "" : endpoint.trim();
        this.cloudPicker = cloudPicker;
    }

    @Override
    protected String endpointFor(Long userId) {
        String picked = cloudPicker.baseUrl(userId, CloudEndpointPicker.SCOPE_OCR);
        if (picked != null && !picked.isBlank()) {
            return picked;
        }
        return ymlEndpoint;
    }

    @Override
    protected String apiKeyFor(Long userId) {
        return cloudPicker.apiKey(userId, CloudEndpointPicker.SCOPE_OCR);
    }

    @Override
    public List<String> supports() {
        return List.of("png", "jpg", "jpeg", "webp");
    }
}
