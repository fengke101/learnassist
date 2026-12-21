package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 复习项（对应 review_item） */
@Data
@TableName("review_item")
public class ReviewItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 所属课程（课程题库）；为空表示未归课程 */
    private Long courseId;

    private Long documentId;

    private Long chunkId;

    private String subject;

    private String name;

    private Integer mastery;

    private Integer reviewCount;

    private OffsetDateTime dueAt;

    private OffsetDateTime lastReviewedAt;

    private OffsetDateTime createdAt;
}
