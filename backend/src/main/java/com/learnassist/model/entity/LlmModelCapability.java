package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 模型与能力的关联（对应数据库 llm_model_capability）。联合主键。
 */
@Data
@TableName("llm_model_capability")
public class LlmModelCapability {

    private Long modelId;

    private Long capabilityId;
}
