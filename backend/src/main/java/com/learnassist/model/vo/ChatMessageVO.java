package com.learnassist.model.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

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

    /** 提示词优化后的提问（为空表示没有优化 / 跳过了预生成） */
    private String optimizedPrompt;

    /** 生成前的回答计划：{goal, steps:[{title, detail, tools}]} */
    private Map<String, Object> plan;

    /** 本轮工具调用足迹：[{name, label, summary, artifactIds}] */
    private List<Map<String, Object>> toolTrace;

    /** 本轮生成的文件/总结/练习卷（不带正文，正文走 /api/artifacts/{id}） */
    private List<ArtifactVO> artifacts;
}
