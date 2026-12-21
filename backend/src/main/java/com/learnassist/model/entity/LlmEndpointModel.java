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
 * 端点下可选的模型（对应数据库 llm_endpoint_model）。
 *
 * <p>同一模型在不同端点可以配不同参数，所以参数存在这一层。
 * modelId 允许为空——用户手填的模型不在 llm_model 表里。
 */
@Data
@TableName(value = "llm_endpoint_model", autoResultMap = true)
public class LlmEndpointModel {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long endpointId;

    private Long modelId;

    /** 冗余存储，手填模型时没有 modelId 也能用 */
    private String modelKey;

    @TableField("is_default")
    private Boolean isDefault;

    /** 该模型能否直接识图（视觉多模态）；云端图片文字识别可选视觉模型直接读图 */
    private Boolean vision;

    /** 最高优先级参数，覆盖 endpoint 与 model */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> params;

    private Boolean enabled;

    private OffsetDateTime createdAt;
}
