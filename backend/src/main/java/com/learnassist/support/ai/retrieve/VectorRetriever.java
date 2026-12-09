package com.learnassist.support.ai.retrieve;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmProvider;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.llm.EndpointResolver;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 向量检索。**可选能力**：没配 EMBED 端点、或库里没有向量时返回空列表，
 * 由 {@link RetrieverRouter} 降级到关键词检索。
 *
 * <p>这样系统不会因为"用户没配向量模型"而不可用——向量是增强，不是前提。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VectorRetriever implements Retriever {

    private final LlmEndpointMapper endpointMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final DocumentChunkMapper chunkMapper;
    private final EndpointResolver resolver;
    private final EmbeddingClient embeddingClient;

    @Override
    public String name() {
        return "vector";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        ResolvedEndpoint embedEndpoint = resolveEmbedEndpoint(ctx.getUserId());
        if (embedEndpoint == null) {
            log.debug("没有可用的 EMBED 端点，向量检索跳过");
            return List.of();
        }

        try {
            float[] vec = embeddingClient.embed(ctx.getQuestion(), embedEndpoint);
            List<RetrievalHit> hits = chunkMapper.searchByVector(
                    ctx.getUserId(), toVectorLiteral(vec), embedEndpoint.modelKey(), limit);
            log.debug("向量检索命中 {} 条（模型 {}）", hits.size(), embedEndpoint.modelKey());
            return hits;
        } catch (Exception e) {
            // 向量检索是增强项，失败不该拖垮整条回答
            log.warn("向量检索失败，交给关键词兜底：{}", e.getMessage());
            return List.of();
        }
    }

    /** 取用户配置的 EMBED 端点并解析成可调用对象 */
    private ResolvedEndpoint resolveEmbedEndpoint(Long userId) {
        List<LlmEndpoint> list = endpointMapper.selectList(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, "EMBED")
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByAsc(LlmEndpoint::getId));

        for (LlmEndpoint ep : list) {
            LlmEndpointModel binding = endpointModelMapper.selectOne(
                    Wrappers.<LlmEndpointModel>lambdaQuery()
                            .eq(LlmEndpointModel::getEndpointId, ep.getId())
                            .last("limit 1"));
            if (binding == null || binding.getModelKey() == null) {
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

    /** float[] → pgvector 的 '[1,2,3]' 字面量 */
    private String toVectorLiteral(float[] vec) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(vec[i]);
        }
        return sb.append("]").toString();
    }
}
