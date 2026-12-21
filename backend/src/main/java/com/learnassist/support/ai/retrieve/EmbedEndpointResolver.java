package com.learnassist.support.ai.retrieve;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmProvider;
import com.learnassist.support.llm.CloudEndpointPicker;
import com.learnassist.support.llm.EndpointResolver;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 取用户配置的 scope=EMBED 端点并解析成可调用对象。
 *
 * <p>单独成类是为了断开依赖环：ChunkVectorIndexer 与 VectorRetriever 都需要它，
 * 而 VectorRetriever → LocalVectorRetriever → ChunkVectorIndexer，不能让索引器再依赖检索器。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmbedEndpointResolver {

    private final LlmEndpointMapper endpointMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final EndpointResolver resolver;
    private final CloudEndpointPicker cloudPicker;

    /** 没有可用的 EMBED 端点时返回 null */
    public ResolvedEndpoint resolve(Long userId) {
        List<LlmEndpoint> list = endpointMapper.selectList(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, "EMBED")
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByAsc(LlmEndpoint::getId));

        // 设置页显式选中的（或默认/第一套）EMBED 配置优先
        LlmEndpoint preferred = cloudPicker.pick(userId, CloudEndpointPicker.SCOPE_EMBED);
        List<LlmEndpoint> ordered = new ArrayList<>();
        if (preferred != null) {
            ordered.add(preferred);
        }
        for (LlmEndpoint ep : list) {
            if (preferred == null || !preferred.getId().equals(ep.getId())) {
                ordered.add(ep);
            }
        }

        for (LlmEndpoint ep : ordered) {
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
            } catch (Exception e) {
                log.debug("EMBED 端点 #{} 解析失败：{}", ep.getId(), e.getMessage());
            }
        }
        return null;
    }
}
