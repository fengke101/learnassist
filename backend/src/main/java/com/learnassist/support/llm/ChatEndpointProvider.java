package com.learnassist.support.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 取用户默认的 CHAT 端点并解析成可调用对象。
 *
 * <p>抽出来是因为对话和出题都要用：之前这段逻辑写在 ChatServiceImpl 里，
 * 出题再抄一遍就成了两份需要同步维护的代码。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatEndpointProvider {

    private final LlmEndpointMapper endpointMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final EndpointResolver resolver;

    /**
     * @throws BizException 没有可用端点时
     */
    public ResolvedEndpoint require(Long userId) {
        List<LlmEndpoint> endpoints = endpointMapper.selectList(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, "CHAT")
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByAsc(LlmEndpoint::getId));

        if (endpoints.isEmpty()) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                    "还没有可用的对话模型，请先到设置页添加一套配置");
        }

        for (LlmEndpoint ep : endpoints) {
            // 一条链接可有多个模型：取默认模型（其次最早的）
            LlmEndpointModel binding = endpointModelMapper.selectOne(
                    Wrappers.<LlmEndpointModel>lambdaQuery()
                            .eq(LlmEndpointModel::getEndpointId, ep.getId())
                            .orderByDesc(LlmEndpointModel::getIsDefault)
                            .orderByAsc(LlmEndpointModel::getId)
                            .last("limit 1"));
            if (binding == null || binding.getModelKey() == null || binding.getModelKey().isBlank()) {
                continue;
            }
            LlmProvider provider = providerMapper.selectById(ep.getProviderId());
            LlmModel model = binding.getModelId() == null
                    ? null : modelMapper.selectById(binding.getModelId());
            try {
                return resolver.resolve(ep, binding, provider, model, List.of());
            } catch (RuntimeException e) {
                log.warn("端点 #{} 解析失败，尝试下一个：{}", ep.getId(), e.getMessage());
            }
        }
        throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                "配置存在但缺少可用模型，请到设置页检查");
    }

    /** 没有可用端点时返回 null，不抛异常 */
    public ResolvedEndpoint optional(Long userId) {
        try {
            return require(userId);
        } catch (BizException e) {
            return null;
        }
    }
}
