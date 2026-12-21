package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmCapabilityMapper;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelCapabilityMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.model.dto.ListModelsDTO;
import com.learnassist.model.dto.LlmConfigSaveDTO;
import com.learnassist.model.dto.TestDraftDTO;
import com.learnassist.model.entity.LlmCapability;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmModelCapability;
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

/**
 * 模型配置 = 一条「链接」(llm_endpoint: baseUrl + API Key + 用途) + 链接下多个模型 (llm_endpoint_model)。
 *
 * <p>同一个用户、同一用途、相同 Base URL 与 API Key 的配置视为同一条链接：
 * 新建时若已存在相同链接，不新建一行，而是把新模型合并进去（避免「一个模型一个链接」）。
 * 每个模型可标记 vision（可直接识图），每条链接有一个默认模型（defaultModel）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmConfigServiceImpl extends ServiceImpl<LlmEndpointMapper, LlmEndpoint>
        implements LlmConfigService {

    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final LlmCapabilityMapper capabilityMapper;
    private final LlmModelCapabilityMapper modelCapabilityMapper;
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

        // 一次性把厂商、模型与模型绑定取出来，避免 N+1
        Map<Long, LlmProvider> providers = providerMapper.selectList(null).stream()
                .collect(Collectors.toMap(LlmProvider::getId, p -> p));
        List<Long> endpointIds = endpoints.stream().map(LlmEndpoint::getId).toList();
        List<LlmEndpointModel> bindings = endpointModelMapper.selectList(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .in(LlmEndpointModel::getEndpointId, endpointIds)
                        .orderByDesc(LlmEndpointModel::getIsDefault)
                        .orderByAsc(LlmEndpointModel::getId));
        Map<Long, List<LlmEndpointModel>> byEndpoint = new LinkedHashMap<>();
        for (LlmEndpointModel b : bindings) {
            byEndpoint.computeIfAbsent(b.getEndpointId(), k -> new ArrayList<>()).add(b);
        }
        Map<Long, LlmModel> models = modelMapper.selectList(null).stream()
                .collect(Collectors.toMap(LlmModel::getId, m -> m));

        List<LlmConfigVO> out = new ArrayList<>(endpoints.size());
        for (LlmEndpoint ep : endpoints) {
            List<LlmEndpointModel> list = byEndpoint.getOrDefault(ep.getId(), List.of());
            LlmEndpointModel binding = pickDefault(list);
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
            vo.setModels(toModelVOs(list));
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

    private List<LlmConfigVO.ModelVO> toModelVOs(List<LlmEndpointModel> list) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        LlmEndpointModel def = pickDefault(list);
        List<LlmConfigVO.ModelVO> out = new ArrayList<>(list.size());
        for (LlmEndpointModel b : list) {
            LlmConfigVO.ModelVO mv = new LlmConfigVO.ModelVO();
            mv.setModel(b.getModelKey());
            mv.setVision(Boolean.TRUE.equals(b.getVision()));
            mv.setIsDefault(def != null && def.getId() != null && def.getId().equals(b.getId()));
            out.add(mv);
        }
        return out;
    }

    /** 默认绑定优先（is_default=true），否则列表第一条 */
    private LlmEndpointModel pickDefault(List<LlmEndpointModel> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        for (LlmEndpointModel b : list) {
            if (Boolean.TRUE.equals(b.getIsDefault())) {
                return b;
            }
        }
        return list.get(0);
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

    /** 期望的模型列表（来自新接口 modelItems；兼容旧单模型字段 model） */
    private static final class Want {
        final String model;
        final Boolean vision;

        Want(String model, Boolean vision) {
            this.model = model;
            this.vision = vision;
        }
    }

    private List<Want> parseDesired(LlmConfigSaveDTO dto) {
        List<Want> desired = new ArrayList<>();
        if (dto.getModelItems() != null) {
            for (LlmConfigSaveDTO.ModelItem it : dto.getModelItems()) {
                if (it == null || it.getModel() == null || it.getModel().isBlank()) {
                    continue;
                }
                String key = it.getModel().trim();
                if (desired.stream().anyMatch(w -> w.model.equals(key))) {
                    continue;
                }
                if (desired.size() >= 30) {
                    break;
                }
                desired.add(new Want(key, it.getVision()));
            }
            return desired;
        }
        if (dto.getModel() != null && !dto.getModel().isBlank()) {
            desired.add(new Want(dto.getModel().trim(), null));
            return desired;
        }
        return null; // 未提供模型信息：更新时保持原样，新建时为空
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LlmConfigVO save(LlmConfigSaveDTO dto, Long id, Long userId) {
        String scope = dto.getScope() == null || dto.getScope().isBlank() ? "CHAT" : dto.getScope().trim().toUpperCase();
        String baseUrl = dto.getBaseUrl().trim();
        List<Want> desired = parseDesired(dto);

        boolean isCreateCall = id == null;
        boolean mergedIntoExisting = false;
        LlmEndpoint endpoint;

        if (id == null) {
            // 同用户 + 同用途 + 同 Base URL + 同 Key = 同一条链接：合并模型而不是新建一条
            LlmEndpoint same = findSameLink(userId, scope, baseUrl, dto.getApiKey());
            if (same != null) {
                endpoint = same;
                id = same.getId();
                mergedIntoExisting = true;
                log.info("相同 Base URL 与 API Key 的链接已存在 #{}（{}），合并模型而不是新建", id, same.getName());
            } else {
                endpoint = new LlmEndpoint();
                endpoint.setUserId(userId);
                endpoint.setProviderId(resolveProviderId(baseUrl).getId());
                endpoint.setStatus("ACTIVE");
                endpoint.setCreatedAt(OffsetDateTime.now());
            }
        } else {
            endpoint = getOwned(id, userId);
        }

        boolean newRow = endpoint.getId() == null || endpoint.getCreatedAt() == null;

        if (!mergedIntoExisting) {
            endpoint.setName(dto.getName().trim());
            endpoint.setScope(scope);
            endpoint.setBaseUrl(baseUrl);
            endpoint.setUpdatedAt(OffsetDateTime.now());
        } else {
            endpoint.setUpdatedAt(OffsetDateTime.now());
        }

        // Key 只有传了才覆盖，避免「编辑时留空」把 Key 清掉；新建必须填
        if (dto.getApiKey() != null && !dto.getApiKey().isBlank()) {
            if (!mergedIntoExisting) {
                ApiKeyCipher.Encrypted enc = cipher.encrypt(dto.getApiKey().trim());
                endpoint.setApiKeyCipher(enc.cipher());
                endpoint.setApiKeyIv(enc.iv());
                endpoint.setApiKeyTag(enc.tag());
                endpoint.setApiKeyMask(cipher.mask(dto.getApiKey().trim()));
            }
        } else if (newRow) {
            throw new BizException(ErrorCode.PARAM_INVALID, "新建配置必须填写 API Key");
        }

        // 参数：合并/更新时没传 extraParams 不清空原参数
        if (!mergedIntoExisting || (dto.getExtraParams() != null && !dto.getExtraParams().isEmpty())) {
            endpoint.setParams(dto.getExtraParams() == null ? Map.of() : dto.getExtraParams());
        }

        // 设为该用途的默认链接（只在新建/编辑保存时传 isDefault；合并默认不抢占）
        if (dto.getIsDefault() != null && (!mergedIntoExisting || Boolean.TRUE.equals(dto.getIsDefault()))) {
            endpoint.setIsDefault(dto.getIsDefault());
        }

        if (newRow) {
            save(endpoint);
        } else {
            updateById(endpoint);
        }
        Long endpointId = endpoint.getId();

        if (dto.getIsDefault() != null && Boolean.TRUE.equals(dto.getIsDefault())) {
            clearOtherDefaults(userId, scope, endpointId);
        }

        // 模型列表：CHAT / EMBED 至少要有一个模型
        List<LlmEndpointModel> existingBindings = endpointModelMapper.selectList(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpointId)
                        .orderByDesc(LlmEndpointModel::getIsDefault)
                        .orderByAsc(LlmEndpointModel::getId));
        Map<String, LlmEndpointModel> existingByKey = new LinkedHashMap<>();
        for (LlmEndpointModel b : existingBindings) {
            if (b.getModelKey() != null) {
                existingByKey.putIfAbsent(b.getModelKey(), b);
            }
        }

        boolean modelInfoProvided = desired != null;
        List<Want> effective = desired;
        if (!modelInfoProvided) {
            // 旧接口只改名字/Key/参数时不动模型列表
            effective = existingBindings.stream()
                    .filter(b -> b.getModelKey() != null && !b.getModelKey().isBlank())
                    .map(b -> new Want(b.getModelKey(), b.getVision()))
                    .toList();
            if (newRow && ("CHAT".equals(scope) || "EMBED".equals(scope))) {
                throw new BizException(ErrorCode.PARAM_INVALID, "对话/向量链接至少需要一个模型");
            }
        }

        // 合并创建：保留原模型，追加/更新本次带来的模型；编辑（带 id）：替换为本次模型列表
        LinkedHashMap<String, Want> finalModels = new LinkedHashMap<>();
        if (mergedIntoExisting) {
            for (LlmEndpointModel b : existingBindings) {
                if (b.getModelKey() == null || b.getModelKey().isBlank()) {
                    continue;
                }
                finalModels.put(b.getModelKey(), new Want(b.getModelKey(), b.getVision()));
            }
        }
        if (effective != null) {
            for (Want w : effective) {
                if (mergedIntoExisting && w.vision == null) {
                    Want old = finalModels.get(w.model);
                    finalModels.put(w.model, new Want(w.model, old != null ? old.vision : null));
                } else {
                    finalModels.put(w.model, w);
                }
            }
        }

        if (finalModels.isEmpty() && ("CHAT".equals(scope) || "EMBED".equals(scope))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "对话/向量链接至少需要一个模型");
        }

        // 删除不在最终集合里的绑定（仅编辑替换时；合并创建只增不减）
        if (!mergedIntoExisting && modelInfoProvided) {
            if (finalModels.isEmpty()) {
                endpointModelMapper.delete(Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpointId));
            } else if (!existingBindings.isEmpty()) {
                endpointModelMapper.delete(Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpointId)
                        .notIn(LlmEndpointModel::getModelKey, finalModels.keySet()));
            }
        }

        // 决定默认模型：显式指定的 > 原默认（还在列表里） > 第一条
        String desiredDefault = dto.getDefaultModel() == null ? null : dto.getDefaultModel().trim();
        String prevDefault = existingBindings.stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsDefault()))
                .map(LlmEndpointModel::getModelKey)
                .findFirst().orElse(null);
        String finalDefault;
        if (!mergedIntoExisting && desiredDefault != null && finalModels.containsKey(desiredDefault)) {
            finalDefault = desiredDefault;
        } else if (prevDefault != null && finalModels.containsKey(prevDefault)) {
            // 合并创建（同链接追加模型）不改原来的默认模型；编辑链接时才按 defaultModel 改
            finalDefault = prevDefault;
        } else if (desiredDefault != null && finalModels.containsKey(desiredDefault)) {
            finalDefault = desiredDefault;
        } else {
            finalDefault = finalModels.isEmpty() ? null : finalModels.keySet().iterator().next();
        }

        // 落库每个模型绑定
        Map<String, LlmEndpointModel> after = new LinkedHashMap<>();
        for (Map.Entry<String, Want> e : finalModels.entrySet()) {
            String key = e.getKey();
            Want w = e.getValue();
            LlmEndpointModel cur = existingByKey.get(key);
            boolean wantDefault = key.equals(finalDefault);
            if (cur != null) {
                boolean changed = false;
                boolean oldVision = Boolean.TRUE.equals(cur.getVision());
                boolean vision = w.vision != null ? w.vision : oldVision;
                if (cur.getVision() == null || vision != oldVision) {
                    cur.setVision(vision);
                    changed = true;
                }
                if (Boolean.TRUE.equals(cur.getIsDefault()) != wantDefault) {
                    cur.setIsDefault(wantDefault);
                    changed = true;
                }
                if (!Boolean.TRUE.equals(cur.getEnabled())) {
                    cur.setEnabled(true);
                    changed = true;
                }
                if (changed) {
                    endpointModelMapper.updateById(cur);
                }
                after.put(key, cur);
            } else {
                LlmEndpointModel nb = new LlmEndpointModel();
                nb.setEndpointId(endpointId);
                nb.setModelKey(key);
                Long modelId = findModelId(endpoint.getProviderId(), key);
                nb.setModelId(modelId);
                nb.setVision(w.vision != null ? w.vision : inferVision(modelId));
                nb.setIsDefault(wantDefault);
                nb.setParams(Map.of());
                nb.setEnabled(true);
                nb.setCreatedAt(OffsetDateTime.now());
                endpointModelMapper.insert(nb);
                after.put(key, nb);
            }
        }

        // 兜底：保证最多只有一条默认
        if (finalDefault != null) {
            for (Map.Entry<String, LlmEndpointModel> e : after.entrySet()) {
                boolean wantDefault = e.getKey().equals(finalDefault);
                if (Boolean.TRUE.equals(e.getValue().getIsDefault()) != wantDefault) {
                    LlmEndpointModel patch = new LlmEndpointModel();
                    patch.setId(e.getValue().getId());
                    patch.setIsDefault(wantDefault);
                    endpointModelMapper.updateById(patch);
                }
            }
        }

        log.info("模型配置已保存 endpoint#{} scope={} models={} default={} merged={}",
                endpointId, scope, finalModels.keySet(), finalDefault, mergedIntoExisting);
        return list(userId).stream()
                .filter(v -> v.getId().equals(endpointId))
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

    /** 编辑回填用：仅本人可读，返回已保存的明文 Key（列表接口仍然只给掩码） */
    @Override
    public String apiKey(Long id, Long userId) {
        LlmEndpoint endpoint = getOwned(id, userId);
        try {
            return cipher.decrypt(endpoint.getApiKeyCipher(), endpoint.getApiKeyIv(), endpoint.getApiKeyTag());
        } catch (Exception e) {
            log.warn("读取已保存密钥失败 endpoint#{}：{}", id, e.getClass().getSimpleName());
            throw new BizException("密钥无法解密，请重新填写 API Key 后保存");
        }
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
        LlmEndpointModel binding = pickDefault(endpointModelMapper.selectList(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpoint.getId())
                        .orderByDesc(LlmEndpointModel::getIsDefault)
                        .orderByAsc(LlmEndpointModel::getId)));
        LlmModel model = binding != null && binding.getModelId() != null
                ? modelMapper.selectById(binding.getModelId()) : null;
        return resolver.resolve(endpoint, binding, provider, model, List.of());
    }

    /** 相同用户+用途+Base URL+明文相同的 Key 的已存在链接（用于合并模型） */
    private LlmEndpoint findSameLink(Long userId, String scope, String baseUrl, String apiKeyPlain) {
        if (apiKeyPlain == null || apiKeyPlain.isBlank()) {
            return null;
        }
        String norm = normalizeUrl(baseUrl);
        String plain = apiKeyPlain.trim();
        List<LlmEndpoint> candidates = list(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, scope)
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByAsc(LlmEndpoint::getId));
        for (LlmEndpoint ep : candidates) {
            if (!normalizeUrl(ep.getBaseUrl()).equals(norm)) {
                continue;
            }
            try {
                String decrypted = cipher.decrypt(ep.getApiKeyCipher(), ep.getApiKeyIv(), ep.getApiKeyTag());
                if (plain.equals(decrypted == null ? null : decrypted.trim())) {
                    return ep;
                }
            } catch (Exception e) {
                log.debug("合并比较时解密旧 Key 失败 endpoint#{}：{}", ep.getId(), e.getMessage());
            }
        }
        return null;
    }

    private String normalizeUrl(String url) {
        if (url == null) {
            return "";
        }
        return url.trim().replaceAll("/+$", "").toLowerCase();
    }

    /** 已知厂商能力字典里是否有 VISION（如 gpt-4o / gpt-4o-mini） */
    private boolean inferVision(Long modelId) {
        if (modelId == null) {
            return false;
        }
        List<LlmModelCapability> links = modelCapabilityMapper.selectList(
                Wrappers.<LlmModelCapability>lambdaQuery().eq(LlmModelCapability::getModelId, modelId));
        if (links == null || links.isEmpty()) {
            return false;
        }
        List<Long> capIds = links.stream().map(LlmModelCapability::getCapabilityId).toList();
        Long cnt = capabilityMapper.selectCount(Wrappers.<LlmCapability>lambdaQuery()
                .in(LlmCapability::getId, capIds)
                .eq(LlmCapability::getCode, "VISION"));
        return cnt != null && cnt > 0;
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

    private void clearOtherDefaults(Long userId, String scope, Long exceptId) {
        LlmEndpoint patch = new LlmEndpoint();
        patch.setIsDefault(false);
        update(patch, Wrappers.<LlmEndpoint>lambdaUpdate()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(scope != null, LlmEndpoint::getScope, scope)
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
