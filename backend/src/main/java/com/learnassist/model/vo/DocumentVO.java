package com.learnassist.model.vo;

import lombok.Data;

import java.time.OffsetDateTime;

/** 文档（字段对齐前端 DocumentItem 类型） */
@Data
public class DocumentVO {

    private Long id;
    /** 前端叫 type，数据库叫 doc_type */
    private String type;
    private String title;
    private String status;
    private Integer progress;
    private Integer pageCount;
    private Integer durationSec;
    private Long sizeBytes;
    private Integer chunkCount;
    private OffsetDateTime updatedAt;
    private String errorMessage;
}
