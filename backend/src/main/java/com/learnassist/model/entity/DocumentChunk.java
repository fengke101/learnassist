package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 知识块（对应 document_chunk）。证据锚点就落在这张表。
 *
 * <p>bbox 是 NUMERIC(6,4)[]，MyBatis 映射 PG 数组比较绕，
 * 首版不映射该字段——检索只需要正文、页码和音频区间就够生成锚点文本。
 */
@Data
@TableName("document_chunk")
public class DocumentChunk {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long documentId;

    private Long pageId;

    private Integer seq;

    private String content;

    private Integer pageNo;

    private Integer audioStartMs;

    private Integer audioEndMs;

    private Integer tokenCount;

    /** 自动抽取的概念标签，逗号分隔 */
    private String concepts;

    /** PENDING / APPROVED / REJECTED */
    private String reviewState;

    private OffsetDateTime createdAt;
}
