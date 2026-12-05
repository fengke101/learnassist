package com.learnassist.support.llm;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmPresetItem;
import com.learnassist.model.entity.LlmProvider;
import com.learnassist.support.llm.crypto.ApiKeyCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 把散落在多张表里的配置拼成一个可直接使用的端点对象。
 *
 * <p>这是"参数三层合并"的落点，也是唯一知道密钥如何解密的地方。
 */
@Component
@RequiredArgsConstructor
public class EndpointResolver {

    private final ApiKeyCipher cipher;

    /**
     * @param endpoint     用户端点（含密文）
     * @param endpointModel 端点下的模型绑定（可为空）
     * @param provider     厂商
     * @param model        模型定义（手填模型时可为空）
     * @param presetItems  选中的预设项（可为空）
     */
    public ResolvedEndpoint resolve(LlmEndpoint endpoint,
                                    LlmEndpointModel endpointModel,
                                    LlmProvider provider,
                                    LlmModel model,
                                    List<LlmPresetItem> presetItems) {

        if (endpoint == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "还没有配置任何模型");
        }
        if (provider == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "端点关联的厂商不存在");
        }

        String modelKey = endpointModel != null && endpointModel.getModelKey() != null
                ? endpointModel.getModelKey()
                : (model != null ? model.getModelKey() : null);
        if (modelKey == null || modelKey.isBlank()) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "这个端点还没有选择模型");
        }

        String apiKey;
        try {
            apiKey = cipher.decrypt(endpoint.getApiKeyCipher(), endpoint.getApiKeyIv(), endpoint.getApiKeyTag());
        } catch (RuntimeException e) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "API Key 解密失败，请重新保存该配置");
        }

        Map<String, Object> params = ParamMerger.merge(
                model == null ? null : model.getDefaultParams(),
                endpoint.getParams(),
                endpointModel == null ? null : endpointModel.getParams(),
                ParamMerger.fromPreset(presetItems)
        );

        return new ResolvedEndpoint(
                endpoint.getId(),
                provider.getCode(),
                provider.getProtocol(),
                endpoint.getBaseUrl(),
                apiKey,
                modelKey,
                endpoint.getScope(),
                endpoint.getTimeoutMs() == null ? 60_000 : endpoint.getTimeoutMs(),
                provider.getModelsPath() == null ? "/models" : provider.getModelsPath(),
                params
        );
    }

    /** 草稿态解析：还没入库的地址与 Key */
    public ResolvedEndpoint resolveDraft(String baseUrl, String apiKey, String modelKey,
                                         String protocol, String modelsPath) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "Base URL 不能为空");
        }
        return new ResolvedEndpoint(
                null, "draft", protocol == null ? "OPENAI_COMPAT" : protocol,
                baseUrl.trim(), apiKey, modelKey, "CHAT",
                30_000, modelsPath == null ? "/models" : modelsPath, Map.of()
        );
    }
}
