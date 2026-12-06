package com.learnassist.model.vo;

import lombok.Data;

import java.util.Map;

@Data
public class PresetVO {

    private Long id;
    /** 稳定标识，系统预设用它，前端可据此做特殊处理 */
    private String code;
    private String name;
    private String description;
    /** AUTO / L1 / L2 / L3 */
    private String helpLevel;
    private Boolean isSystem;
    /** 是否可编辑：系统预设为 false，用户预设为 true */
    private Boolean editable;
    /** 预设提示词（角色与风格） */
    private String prompt;
    private Map<String, Object> params;
}
