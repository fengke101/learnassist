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
 * 厂商（对应数据库 llm_provider）。
 *
 * <p>这是模型域的"抽象基类"：所有厂商共有的属性在这里，
 * 协议差异靠 protocol 字段分派，不靠继承。
 */
@Data
@TableName(value = "llm_provider", autoResultMap = true)
public class LlmProvider {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** deepseek / openai / ollama ... */
    private String code;

    private String name;

    /** OPENAI_COMPAT / ANTHROPIC / GEMINI / OLLAMA / CUSTOM */
    private String protocol;

    private String defaultBaseUrl;

    /** BEARER / X_API_KEY / QUERY / NONE */
    private String authStyle;

    private String modelsPath;

    private String chatPath;

    private String embedPath;

    private String docUrl;

    private String icon;

    /** 协议差异的扩展位 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> options;

    private Boolean enabled;

    private Integer sortOrder;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
