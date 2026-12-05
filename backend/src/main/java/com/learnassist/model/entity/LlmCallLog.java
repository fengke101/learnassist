package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 模型调用日志（对应数据库 llm_call_log）。
 *
 * <p>只记元数据，绝不记录提示词原文与 API Key。
 */
@Data
@TableName("llm_call_log")
public class LlmCallLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long endpointId;

    private String modelKey;

    /** CHAT / EMBED / ASR / LIST_MODELS / TEST */
    private String operation;

    /** OK / ERROR / TIMEOUT */
    private String status;

    private Integer httpStatus;

    private Integer latencyMs;

    private Integer tokenIn;

    private Integer tokenOut;

    private BigDecimal costEstimate;

    private String errorCode;

    private String traceId;

    private OffsetDateTime createdAt;
}
