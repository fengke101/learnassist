package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.learnassist.config.mybatis.JsonbTypeHandler;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 用户配置的接入点（对应数据库 llm_endpoint）。
 *
 * <p>这是 LlmProvider 的"实例"：厂商是模板，端点才持有 Key 和地址。
 *
 * <p>API Key 不存明文，拆成 cipher / iv / tag 三段，另存 mask 供展示。
 */
@Data
@TableName(value = "llm_endpoint", autoResultMap = true)
public class LlmEndpoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long providerId;

    private String name;

    /** CHAT / EMBED / ASR */
    private String scope;

    private String baseUrl;

    /** AES-256-GCM 密文 */
    private byte[] apiKeyCipher;

    private byte[] apiKeyIv;

    private byte[] apiKeyTag;

    /** 展示用掩码，如 sk-****9f2a */
    private String apiKeyMask;

    private Integer timeoutMs;

    private Integer maxRetries;

    /** 端点级默认参数，优先级高于 model.defaultParams */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> params;

    /** ACTIVE / INVALID / DISABLED */
    private String status;

    private OffsetDateTime lastCheckedAt;

    private Integer lastLatencyMs;

    @TableField("is_default")
    private Boolean isDefault;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
