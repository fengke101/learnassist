package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 参数定义（对应数据库 llm_param_def）。
 *
 * <p>前端"自定义请求参数"面板靠这张表渲染控件类型与校验范围，
 * 所以新增参数只要插一行数据，前后端都不用改代码。
 */
@Data
@TableName("llm_param_def")
public class LlmParamDef {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** temperature / top_p / response_format ... */
    private String code;

    private String name;

    /** STRING / NUMBER / INTEGER / BOOLEAN / JSON */
    private String valueType;

    private String defaultValue;

    private BigDecimal minValue;

    private BigDecimal maxValue;

    /** CHAT / EMBED / ASR / ALL */
    private String appliesTo;

    private String description;

    private Boolean enabled;
}
