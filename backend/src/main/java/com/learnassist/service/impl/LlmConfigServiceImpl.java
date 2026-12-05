package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.model.dto.ListModelsDTO;
import com.learnassist.model.dto.LlmConfigSaveDTO;
import com.learnassist.model.dto.TestDraftDTO;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmProvider;
import com.learnassist.model.vo.ConnectionTestVO;
import com.learnassist.model.vo.LlmConfigVO;
import com.learnassist.model.vo.ProviderPresetVO;
import com.learnassist.model.vo.RemoteModelVO;
import com.learnassist.service.LlmConfigService;
import com.learnassist.support.llm.EndpointResolver;
import com.learnassist.support.llm.LlmGateway;
import com.learnassist.support.llm.ResolvedEndpoint;
import com.learnassist.support.llm.adapter.LlmAdapter;
import com.learnassist.support.llm.crypto.ApiKeyCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class LlmConfigServiceImpl extends ServiceImpl<LlmEndpointMapper, LlmEndpoint>
        implements LlmConfigService {

    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final ApiKeyCipher cipher;
    private final EndpointResolver resolver;
    private final LlmGateway gateway;

    /* ==================== 查询 ==================== */

    @Override
    public List<LlmConfigVO> list(Long userId) {
        List<LlmEndpoint> endpoints = list(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .ne(LlmEndpoint::getStatus, "DISABLED")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByDesc(LlmEndpoint::getId));

        if (endpoints.isEmpty()) {
            return List.of();
        }

        // 一次性把厂商与模型取出来，避免 N+1
        Map<Long, LlmProvider> providers = providerMapper.selectList(null).stream()
                .collect(Collectors.toMap(LlmProvider::getId, p -> p));

        List<Long> endpointIds = endpoints.stream().map(LlmEndpoint::getId).toList();
        List<LlmEndpointModel> bindings = endpointModelMapper.selectList(
                Wrappers.<LlmEndpointModel>lambdaQuery().in(LlmEndpointModel::getEndpointId, endpointIds));

        Map<Long, LlmEndpointModel> bindingByEndpoint = new LinkedHashMap<>();
        for (LlmEndpointModel b : bindings) {
            // 优先取默认绑定，否则取第一条
            bindingByEndpoint.merge(b.getEndpointId(), b,
                    (old, cur) -> Boolean.TRUE.equals(cur.getIsDefault()) ? cur : old);
        }

        Map<Long, LlmModel> models = modelMapper.selectList(null).stream()
                .collect(Collectors.toMap(LlmModel::getId, m -> m));

        List<LlmConfigVO> out = new ArrayList<>(endpoints.size());
        for (LlmEndpoint ep : endpoints) {
            LlmEndpointModel binding = bindingByEndpoint.get(ep.getId());
            LlmProvider provider = providers.get(ep.getProviderId());
            LlmModel model = binding != null && binding.getModelId() != null
                    ? models.get(binding.getModelId()) : null;

            LlmConfigVO vo = new LlmConfigVO();
            vo.setId(ep.getId());
            vo.setName(ep.getName());
            vo.setScope(ep.getScope());
            vo.setBaseUrl(ep.getBaseUrl());
            vo.setApiKeyMasked(ep.getApiKeyMask());
            vo.setModel(binding != null ? binding.getModelKey() : null);
            vo.setDim(model != null ? model.getDimension() : null);
            vo.setIsDefault(ep.getIsDefault());
            vo.setProviderCode(provider != null ? provider.getCode() : null);
            // 参数统一存在 endpoint.params；binding.params 是预留的模型级覆盖，
            // 为空时不要用它盖掉端点级的值
            Map<String, Object> extra = binding != null && binding.getParams() != null
                    && !binding.getParams().isEmpty()
                    ? binding.getParams() : ep.getParams();
            vo.setExtraParams(extra);
            out.add(vo);
        }
        return out;
    }

    @Override
    public List<ProviderPresetVO> presets() {
        List<LlmProvider> providers = providerMapper.selectList(
                Wrappers.<LlmProvider>lambdaQuery().eq(LlmProvider::getEnabled, true)
                        .orderByAsc(LlmProvider::getSortOrder));

        List<LlmModel> models = modelMapper.selectList(
                Wrappers.<LlmModel>lambdaQuery().eq(LlmModel::getEnabled, true));

        Map<Long, List<LlmModel>> byProvider = models.stream()
                .collect(Collectors.groupingBy(LlmModel::getProviderId));

        return providers.stream().map(p -> {
            ProviderPresetVO vo = new ProviderPresetVO();
            vo.setKey(p.getCode());
            vo.setName(p.getName());
            vo.setBaseUrl(p.getDefaultBaseUrl());
            vo.setProtocol(p.getProtocol());
            List<LlmModel> list = byProvider.getOrDefault(p.getId(), List.of());
            vo.setChatModels(list.stream().filter(m -> "CHAT".equals(m.getScope()))
                    .map(LlmModel::getModelKey).toList());
            vo.setEmbedModels(list.stream().filter(m -> "EMBED".equals(m.getScope()))
                    .map(LlmModel::getModelKey).toList());
            return vo;
        }).toList();
    }

    /* ==================== 写入 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LlmConfigVO save(LlmConfigSaveDTO dto, Long id, Long userId) {
        LlmEndpoint endpoint;
        if (id == null) {
            endpoint = new LlmEndpoint();
            endpoint.setUserId(userId);
            endpoint.setProviderId(resolveProviderId(dto.getBaseUrl()).getId());
            endpoint.setStatus("ACTIVE");
            endpoint.setCreatedAt(OffsetDateTime.now());
        } else {
            endpoint = getOwned(id, userId);
        }

        endpoint.setName(dto.getName().trim());
        endpoint.setScope(dto.getScope() == null ? "CHAT" : dto.getScope());
        endpoint.setBaseUrl(dto.getBaseUrl().trim());
        endpoint.setUpdatedAt(OffsetDateTime.now());

        // Key 只有传了才覆盖，避免"编辑时留空"把 Key 清掉
        if (dto.getApiKey() != null && !dto.getApiKey().isBlank()) {
            ApiKeyCipher.Encrypted enc = cipher.encrypt(dto.getApiKey().trim());
            endpoint.setApiKeyCipher(enc.cipher());
            endpoint.setApiKeyIv(enc.iv());
            endpoint.setApiKeyTag(enc.tag());
            endpoint.setApiKeyMask(cipher.mask(dto.getApiKey().trim()));
        } else if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "新建配置必须填写 API Key");
        }

        if (dto.getIsDefault() != null) {
            endpoint.setIsDefault(dto.getIsDefault());
            if (Boolean.TRUE.equals(dto.getIsDefault())) {
                clearOtherDefaults(userId, id);
            }
        }

        endpoint.setParams(dto.getExtraParams() == null ? Map.of() : dto.getExtraParams());

        if (id == null) {
            save(endpoint);
        } else {
            updateById(endpoint);
        }

        // 绑定模型：一个端点只保留一条绑定记录
        LlmEndpointModel binding = endpointModelMapper.selectOne(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpoint.getId())
                        .last("limit 1"));

        if (binding == null) {
            binding = new LlmEndpointModel();
            binding.setEndpointId(endpoint.getId());
            binding.setCreatedAt(OffsetDateTime.now());
            binding.setIsDefault(true);
            binding.setEnabled(true);
        }
        binding.setModelKey(dto.getModel());
        binding.setModelId(findModelId(endpoint.getProviderId(), dto.getModel()));
        binding.setParams(Map.of());   // 参数统一存在 endpoint 层，绑定层不再重复存
        if (binding.getId() == null) {
            endpointModelMapper.insert(binding);
        } else {
            endpointModelMapper.updateById(binding);
        }

        log.info("模型配置已保存 endpoint#{} provider={} model={}", endpoint.getId(),
                endpoint.getProviderId(), dto.getModel());
        return list(userId).stream()
                .filter(v -> v.getId().equals(endpoint.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException("保存成功但回读失败"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long id, Long userId) {
        LlmEndpoint endpoint = getOwned(id, userId);
        // 外键 ON DELETE CASCADE 会带走 endpoint_model，这里显式删便于日志
        endpointModelMapper.delete(Wrappers.<LlmEndpointModel>lambdaQuery()
                .eq(LlmEndpointModel::getEndpointId, endpoint.getId()));
        removeById(endpoint.getId());
        log.info("模型配置已删除 endpoint#{}", id);
    }

    /* ==================== 连接测试与模型列表 ==================== */

    @Override
    public ConnectionTestVO test(Long id, Long userId) {
        LlmEndpoint endpoint = getOwned(id, userId);
        ResolvedEndpoint resolved = resolveSaved(endpoint);

        long start = System.currentTimeMillis();
        LlmAdapter.ConnectionTest result = gateway.test(resolved);
        int latency = result.latencyMs() > 0 ? result.latencyMs()
                : (int) (System.currentTimeMillis() - start);

        // 回写探测结果，列表页可以直接显示"上次检测 xx ms"
        LlmEndpoint patch = new LlmEndpoint();
        patch.setId(endpoint.getId());
        patch.setLastCheckedAt(OffsetDateTime.now());
        patch.setLastLatencyMs(latency);
        updateById(patch);

        return toTestVO(result, latency);
    }

    @Override
    public List<RemoteModelVO> listModels(ListModelsDTO dto) {
        LlmProvider provider = dto.getProviderCode() == null
                ? resolveProviderByUrl(dto.getBaseUrl())
                : findProviderByCode(dto.getProviderCode());

        // 拉列表不需要模型，传个占位
        ResolvedEndpoint resolved = resolver.resolveDraft(
                dto.getBaseUrl(), dto.getApiKey(), "__probe__",
                provider.getProtocol(),
                provider.getModelsPath() == null ? "/models" : provider.getModelsPath());

        return gateway.listModels(resolved).stream()
                .map(m -> new RemoteModelVO(m.id(), m.ownedBy(), m.contextLength()))
                .toList();
    }

    @Override
    public ConnectionTestVO testDraft(TestDraftDTO dto) {
        LlmProvider provider = dto.getProviderCode() == null
                ? resolveProviderByUrl(dto.getBaseUrl())
                : findProviderByCode(dto.getProviderCode());

        ResolvedEndpoint resolved = resolver.resolveDraft(
                dto.getBaseUrl(), dto.getApiKey(), dto.getModel(),
                provider.getProtocol(),
                provider.getModelsPath() == null ? "/models" : provider.getModelsPath());

        long start = System.currentTimeMillis();
        LlmAdapter.ConnectionTest result = gateway.test(resolved);
        int latency = result.latencyMs() > 0 ? result.latencyMs()
                : (int) (System.currentTimeMillis() - start);
        return toTestVO(result, latency);
    }

    /* ==================== 内部 ==================== */

    private LlmEndpoint getOwned(Long id, Long userId) {
        LlmEndpoint endpoint = getById(id);
        if (endpoint == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "配置不存在");
        }
        if (!userId.equals(endpoint.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问这条配置");
        }
        return endpoint;
    }

    private ResolvedEndpoint resolveSaved(LlmEndpoint endpoint) {
        LlmProvider provider = providerMapper.selectById(endpoint.getProviderId());
        LlmEndpointModel binding = endpointModelMapper.selectOne(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpoint.getId())
                        .last("limit 1"));
        LlmModel model = binding != null && binding.getModelId() != null
                ? modelMapper.selectById(binding.getModelId()) : null;
        return resolver.resolve(endpoint, binding, provider, model, List.of());
    }

    private LlmProvider resolveProviderId(String baseUrl) {
        return resolveProviderByUrl(baseUrl);
    }

    /** 按 baseUrl 反查厂商，匹配不到就用 custom */
    private LlmProvider resolveProviderByUrl(String baseUrl) {
        if (baseUrl != null) {
            String normalized = baseUrl.trim().toLowerCase();
            List<LlmProvider> all = providerMapper.selectList(
                    Wrappers.<LlmProvider>lambdaQuery().eq(LlmProvider::getEnabled, true));
            for (LlmProvider p : all) {
                String def = p.getDefaultBaseUrl();
                if (def != null && def.toLowerCase().equals(normalized)) {
                    return p;
                }
            }
            for (LlmProvider p : all) {
                String def = p.getDefaultBaseUrl();
                if (def != null && normalized.startsWith(def.toLowerCase())) {
                    return p;
                }
            }
        }
        return findProviderByCode("custom");
    }

    private LlmProvider findProviderByCode(String code) {
        LlmProvider p = providerMapper.selectOne(
                Wrappers.<LlmProvider>lambdaQuery().eq(LlmProvider::getCode, code).last("limit 1"));
        if (p == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "厂商不存在：" + code);
        }
        return p;
    }

    private Long findModelId(Long providerId, String modelKey) {
        if (modelKey == null || modelKey.isBlank()) {
            return null;
        }
        LlmModel m = modelMapper.selectOne(Wrappers.<LlmModel>lambdaQuery()
                .eq(LlmModel::getProviderId, providerId)
                .eq(LlmModel::getModelKey, modelKey)
                .last("limit 1"));
        return m == null ? null : m.getId();
    }

    private void clearOtherDefaults(Long userId, Long exceptId) {
        LlmEndpoint patch = new LlmEndpoint();
        patch.setIsDefault(false);
        update(patch, Wrappers.<LlmEndpoint>lambdaUpdate()
                .eq(LlmEndpoint::getUserId, userId)
                .ne(exceptId != null, LlmEndpoint::getId, exceptId));
    }

    private ConnectionTestVO toTestVO(LlmAdapter.ConnectionTest result, int latency) {
        ConnectionTestVO vo = new ConnectionTestVO();
        vo.setOk(result.ok());
        vo.setLatencyMs(latency);
        vo.setModels(result.models());
        vo.setTokenIn(result.tokenIn());
        vo.setTokenOut(result.tokenOut());
        vo.setCostEstimate(result.costEstimate());
        vo.setCapabilities(Map.of(
                "stream", true,
                "jsonMode", true,
                "systemRole", true,
                "toolCall", false
        ));
        return vo;
    }
}
