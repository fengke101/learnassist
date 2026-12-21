package com.learnassist.support.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.service.AppConfigService;
import com.learnassist.support.llm.crypto.ApiKeyCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 云端模式（ASR / OCR / EMBED）的端点选择。
 *
 * <p>云端模式不再单独维护一套 URL：直接复用「模型配置」里已配置的 llm_endpoint。
 * 用户在设置页选中哪一套就存在 user_config（cloud-endpoint.*）；没选 / 选中的已删或改类型时，
 * 退回该用户该类型里默认或最早的一套。都没有才返回 null。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CloudEndpointPicker {

    public static final String SCOPE_ASR = "ASR";
    public static final String SCOPE_OCR = "OCR";
    public static final String SCOPE_EMBED = "EMBED";

    public static final String KEY_ASR = "cloud-endpoint.asr";
    public static final String KEY_OCR = "cloud-endpoint.ocr";
    public static final String KEY_EMBED = "cloud-endpoint.embed";

    private final AppConfigService appConfigService;
    private final LlmEndpointMapper endpointMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final ApiKeyCipher cipher;

    /** scope → user_config 键；不认识的作用域返回 null */
    public static String keyOf(String scope) {
        if (SCOPE_ASR.equalsIgnoreCase(scope)) {
            return KEY_ASR;
        }
        if (SCOPE_OCR.equalsIgnoreCase(scope)) {
            return KEY_OCR;
        }
        if (SCOPE_EMBED.equalsIgnoreCase(scope)) {
            return KEY_EMBED;
        }
        return null;
    }

    public static boolean supported(String scope) {
        return keyOf(scope) != null;
    }

    /**
     * 用户显式选中的端点 id：只认当前用户自己的、同类型的 ACTIVE 端点；
     * 没选（空串）或指向已删除/已改类型/停用的配置时返回 null。
     */
    public Long selectedId(Long userId, String scope) {
        String key = keyOf(scope);
        if (key == null || userId == null) {
            return null;
        }
        String raw = appConfigService.getString(key, userId);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            Long id = Long.parseLong(raw.trim());
            LlmEndpoint ep = endpointMapper.selectById(id);
            if (ep == null || !userId.equals(ep.getUserId())
                    || !validForScope(ep, scope)
                    || !"ACTIVE".equals(ep.getStatus())) {
                return null;
            }
            return id;
        } catch (NumberFormatException e) {
            log.warn("cloud-endpoint 配置值不是数字（key={}）：{}", key, raw);
            return null;
        }
    }

    /**
     * 这条链接能不能用于某用途：普通情况必须同 scope；
     * 例外：图片文字识别(OCR) 允许直接选「带视觉模型的对话链接」——视觉模型可直接读图。
     */
    private boolean validForScope(LlmEndpoint ep, String scope) {
        if (scope.equalsIgnoreCase(ep.getScope())) {
            return true;
        }
        return SCOPE_OCR.equalsIgnoreCase(scope)
                && "CHAT".equalsIgnoreCase(ep.getScope())
                && visionBinding(ep.getId()) != null;
    }

    /** 该链接下标记为「视觉」的模型（优先默认模型）；没有返回 null */
    public LlmEndpointModel visionBinding(Long endpointId) {
        if (endpointId == null) {
            return null;
        }
        List<LlmEndpointModel> list = endpointModelMapper.selectList(
                Wrappers.<LlmEndpointModel>lambdaQuery()
                        .eq(LlmEndpointModel::getEndpointId, endpointId)
                        .eq(LlmEndpointModel::getVision, true)
                        .eq(LlmEndpointModel::getEnabled, true)
                        .orderByDesc(LlmEndpointModel::getIsDefault)
                        .orderByAsc(LlmEndpointModel::getId)
                        .last("limit 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 选中的优先，否则该用户该类型的默认/最早一条；没有返回 null */
    public LlmEndpoint pick(Long userId, String scope) {
        if (userId == null || scope == null) {
            return null;
        }
        Long selected = selectedId(userId, scope);
        if (selected != null) {
            LlmEndpoint ep = endpointMapper.selectById(selected);
            if (ep != null) {
                return ep;
            }
        }
        List<LlmEndpoint> list = endpointMapper.selectList(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, scope)
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByAsc(LlmEndpoint::getId)
                .last("limit 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 选中端点的 Base URL；没有端点返回 null */
    public String baseUrl(Long userId, String scope) {
        LlmEndpoint ep = pick(userId, scope);
        if (ep == null || ep.getBaseUrl() == null || ep.getBaseUrl().isBlank()) {
            return null;
        }
        return ep.getBaseUrl().trim();
    }

    /** 选中端点的 API Key 明文（调用外部端点时带 Authorization: Bearer）；没有返回 null */
    public String apiKey(Long userId, String scope) {
        LlmEndpoint ep = pick(userId, scope);
        if (ep == null || ep.getApiKeyCipher() == null || ep.getApiKeyCipher().length == 0) {
            return null;
        }
        try {
            String key = cipher.decrypt(ep.getApiKeyCipher(), ep.getApiKeyIv(), ep.getApiKeyTag());
            return key == null || key.isBlank() ? null : key.trim();
        } catch (Exception e) {
            log.warn("云端端点 #{} 的 API Key 解密失败：{}", ep.getId(), e.getMessage());
            return null;
        }
    }

    /** 保存选择：endpointId=null 清空（回退默认/第一套）；校验端点归属、用途与状态 */
    public void select(Long userId, String scope, Long endpointId) {
        String key = keyOf(scope);
        if (key == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "不支持的云端类型：" + scope);
        }
        if (endpointId != null) {
            LlmEndpoint ep = endpointMapper.selectById(endpointId);
            if (ep == null || !userId.equals(ep.getUserId())) {
                throw new BizException(ErrorCode.NOT_FOUND, "这套模型配置不存在或不属于你");
            }
            if (!validForScope(ep, scope)) {
                if (SCOPE_OCR.equalsIgnoreCase(scope) && "CHAT".equalsIgnoreCase(ep.getScope())) {
                    throw new BizException(ErrorCode.PARAM_INVALID,
                            "所选对话链接里没有标记为「视觉」的模型，不能用于图片文字识别");
                }
                throw new BizException(ErrorCode.PARAM_INVALID, "这套配置的用途不是「" + scope + "」");
            }
            if (!"ACTIVE".equals(ep.getStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "这套配置当前不可用");
            }
        }
        appConfigService.putString(key, userId, endpointId == null ? "" : String.valueOf(endpointId),
                "云端 " + scope + " 模式选用的模型配置 id（空=用默认/第一套）");
    }
}
