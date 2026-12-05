package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 预设里的一条参数（对应数据库 llm_preset_item）。
 */
@Data
@TableName("llm_preset_item")
public class LlmPresetItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long presetId;

    private String paramCode;

    /** 统一按字符串存，使用时再转成目标类型 */
    private String valueText;
}
