package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 解析任务（对应 ingest_task） */
@Data
@TableName("ingest_task")
public class IngestTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long documentId;

    /** PARSE / EMBED / OCR / ASR */
    private String taskType;

    /** PENDING / RUNNING / DONE / FAILED / CANCELLED */
    private String status;

    private Integer progress;

    private String message;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;

    private OffsetDateTime createdAt;
}
