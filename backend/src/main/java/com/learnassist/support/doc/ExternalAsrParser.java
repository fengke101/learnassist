package com.learnassist.support.doc;

import com.learnassist.support.llm.CloudEndpointPicker;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 音频转写（ASR）。同样依赖外部服务：本地不跑语音模型，端点没配就明确报错。
 *
 * <p>端点优先取设置页云端模式选中的那套模型配置（llm_endpoint，scope=ASR）的 Base URL；
 * 没配任何 ASR 配置时兼容旧版 app_config 里单独填的 URL（ingest.asr-endpoint）。
 */
@Component
public class ExternalAsrParser extends ExternalDocumentParser {

    private final AsrEndpointHolder endpointHolder;
    private final CloudEndpointPicker cloudPicker;

    public ExternalAsrParser(AsrEndpointHolder endpointHolder, CloudEndpointPicker cloudPicker) {
        super("ASR", endpointHolder::endpoint, AsrEndpointHolder.CONFIG_HINT);
        this.endpointHolder = endpointHolder;
        this.cloudPicker = cloudPicker;
    }

    @Override
    protected String endpointFor(Long userId) {
        String picked = cloudPicker.baseUrl(userId, CloudEndpointPicker.SCOPE_ASR);
        if (picked != null && !picked.isBlank()) {
            return picked;
        }
        // 旧版单独配置的 URL 兜底（升级前的数据不丢）
        return endpointHolder.endpoint(userId);
    }

    @Override
    protected String apiKeyFor(Long userId) {
        return cloudPicker.apiKey(userId, CloudEndpointPicker.SCOPE_ASR);
    }

    @Override
    public List<String> supports() {
        return List.of("mp3", "wav", "m4a");
    }
}
