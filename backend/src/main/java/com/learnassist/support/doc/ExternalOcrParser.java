package com.learnassist.support.doc;

import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.support.llm.CloudEndpointPicker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

/**
 * 图片 OCR（走外部服务 / 视觉模型）。
 *
 * <p>云端图片文字识别支持两种端点（都在设置页「图片文字识别·云端」选择）：
 * <ol>
 *   <li>用途为「识图」(scope=OCR) 的链接：按本项目旧约定 POST 原始字节到 Base URL，
 *       返回 {pages:[{paragraphs:[...]}]}；</li>
 *   <li>带视觉模型的「对话」链接：把图片以 data URL 发给该视觉模型的 chat/completions 直接读图
 *       （见 {@link VisionOcrClient}）。</li>
 * </ol>
 * 都没选/没配时兼容 application.yml 的 learnassist.ingest.ocr-endpoint。
 */
@Component
public class ExternalOcrParser extends ExternalDocumentParser {

    private final String ymlEndpoint;
    private final CloudEndpointPicker cloudPicker;
    private final VisionOcrClient visionOcrClient;

    public ExternalOcrParser(@Value("${learnassist.ingest.ocr-endpoint:}") String endpoint,
                             CloudEndpointPicker cloudPicker,
                             VisionOcrClient visionOcrClient) {
        super("OCR", endpoint, "模型配置中用途为「识图」的端点，或带视觉模型的对话链接（设置页·图片文字识别里选择）");
        this.ymlEndpoint = endpoint == null ? "" : endpoint.trim();
        this.cloudPicker = cloudPicker;
        this.visionOcrClient = visionOcrClient;
    }

    @Override
    public ParsedDocument parse(Path file, Long userId) throws Exception {
        LlmEndpoint target = cloudPicker.pick(userId, CloudEndpointPicker.SCOPE_OCR);
        if (target != null && !CloudEndpointPicker.SCOPE_OCR.equalsIgnoreCase(target.getScope())) {
            if (!"CHAT".equalsIgnoreCase(target.getScope())) {
                throw new IllegalStateException("所选云端配置不支持图片文字识别");
            }
            LlmEndpointModel vm = cloudPicker.visionBinding(target.getId());
            if (vm == null) {
                throw new IllegalStateException("所选对话链接里没有标记为「视觉」的模型，无法直接识图");
            }
            return visionOcrClient.recognize(file, target.getBaseUrl(),
                    cloudPicker.apiKey(userId, CloudEndpointPicker.SCOPE_OCR),
                    vm.getModelKey(), mimeOf(file));
        }
        return super.parse(file, userId);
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

    private String mimeOf(Path file) {
        String n = file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase();
        if (n.endsWith(".png")) {
            return "image/png";
        }
        if (n.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }
}
