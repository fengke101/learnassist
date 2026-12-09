package com.learnassist.model.vo;

import lombok.Data;

import java.time.OffsetDateTime;

/** 文档（字段对齐前端 DocumentItem 类型） */
@Data
public class DocumentVO {

    private Long id;
    /** 前端叫 type，数据库叫 doc_type */
    private String type;
    /**
     * 真实扩展名（pdf / docx / doc / md ...）。
     *
     * <p>type 是粗分类，doc 和 docx 都归到 DOCX，但两者要用不同的渲染器，
     * 所以前端还得知道真正的格式。
     */
    private String format;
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
