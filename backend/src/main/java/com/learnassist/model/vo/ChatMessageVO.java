package com.learnassist.model.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** 消息（字段对齐前端 ChatMessage 类型） */
@Data
public class ChatMessageVO {

    private Long id;
    private String role;
    private String content;
    private String helpLevel;
    private String helpReason;
    private List<CitationVO> citations;
    private Integer tokenIn;
    private Integer tokenOut;
    private BigDecimal costEstimate;
    private OffsetDateTime createdAt;
}
