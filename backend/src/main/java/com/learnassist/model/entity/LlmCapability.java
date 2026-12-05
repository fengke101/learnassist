package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 能力字典（对应数据库 llm_capability）。
 * CHAT / EMBEDDING / ASR / VISION / STREAM / JSON_MODE / TOOL
 */
@Data
@TableName("llm_capability")
public class LlmCapability {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    /** MODALITY / FEATURE */
    private String category;

    private String description;
}
