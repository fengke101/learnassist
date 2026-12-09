package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 对应 review_session */
@Data
@TableName("review_session")
public class ReviewSession {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Integer total;

    private Integer answered;

    private Integer correctCount;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;
}
