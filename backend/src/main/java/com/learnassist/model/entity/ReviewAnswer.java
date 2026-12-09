package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 对应 review_answer */
@Data
@TableName("review_answer")
public class ReviewAnswer {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private Long questionId;

    private String chosenKey;

    private Boolean correct;

    private Boolean skipped;

    private Boolean usedHint;

    private OffsetDateTime answeredAt;
}
