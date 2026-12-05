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
 * 模型（对应数据库 llm_model）。可插拔的能力单元。
 */
@Data
@TableName(value = "llm_model", autoResultMap = true)
public class LlmModel {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long providerId;

    /** 厂商返回的模型 id，如 deepseek-chat */
    private String modelKey;

    private String displayName;

    /** CHAT / EMBED / ASR */
    private String scope;

    private Integer contextLength;

    private Integer maxOutputTokens;

    /** 仅 EMBED 模型使用 */
    private Integer dimension;

    /** true 表示可从 /models 拉到，false 表示需手填 */
    private Boolean discoverable;

    /** 厂商默认参数，优先级最低 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> defaultParams;

    private Boolean enabled;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
