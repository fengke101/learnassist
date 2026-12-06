package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 参数预设（对应数据库 llm_preset）。
 * userId 为 null 表示系统内置预设，所有用户可见。
 */
@Data
@TableName("llm_preset")
public class LlmPreset {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String code;

    private String name;

    /** CHAT / EMBED / ASR / ALL */
    private String scope;

    private String description;

    @TableField("is_system")
    private Boolean isSystem;

    /** AUTO 交给规则链；L1/L2/L3 强制该强度 */
    private String defaultHelpLevel;

    /** 预设的提示词主体（角色与风格），用户可编辑 */
    private String prompt;

    private Boolean enabled;

    private OffsetDateTime createdAt;
}
