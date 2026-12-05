package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 文档（对应 document）。 */
@Data
@TableName("document")
public class Document {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    private String title;

    /** PDF / PPTX / DOCX / MARKDOWN / IMAGE / AUDIO */
    private String docType;

    /** UPLOADING / PARSING / EMBEDDING / READY / FAILED */
    private String status;

    private Integer progress;

    private Integer pageCount;

    private Integer durationSec;

    private Long sizeBytes;

    private String storageKey;

    private String contentHash;

    private Integer chunkCount;

    private String errorMessage;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
