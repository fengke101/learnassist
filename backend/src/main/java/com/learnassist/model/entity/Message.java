package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** 消息（对应 message）。 */
@Data
@TableName("message")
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

    private OffsetDateTime createdAt;
}
