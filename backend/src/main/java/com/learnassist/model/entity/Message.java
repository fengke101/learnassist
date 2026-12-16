package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.learnassist.config.mybatis.JsonbListTypeHandler;
import com.learnassist.config.mybatis.JsonbTypeHandler;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** 消息（对应 message）。 */
@Data
@TableName(value = "message", autoResultMap = true)
public class Message {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;

    /** USER / ASSISTANT / SYSTEM */
    private String role;

    private String content;

    /** L1 / L2 / L3 */
    private String helpLevel;

    private String helpReason;

    private Long endpointId;

    private String modelKey;

    private Integer tokenIn;

    private Integer tokenOut;

    private BigDecimal costEstimate;

    private Integer latencyMs;

    private String traceId;

    /** 提示词优化后的提问（为空表示未做优化/跳过了预生成） */
    private String optimizedPrompt;

    /** 生成前的回答计划：{goal, steps:[{title, detail, tools}]} */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> planJson;

    /** 本轮工具调用足迹：[{name, label, summary, artifactIds}] */
    @TableField(typeHandler = JsonbListTypeHandler.class)
    private List<Map<String, Object>> toolTrace;

    private OffsetDateTime createdAt;
}
