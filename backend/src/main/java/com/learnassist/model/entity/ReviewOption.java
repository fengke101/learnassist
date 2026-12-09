package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 对应 review_option */
@Data
@TableName("review_option")
public class ReviewOption {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long questionId;

    /** A / B / C / D */
    private String optionKey;

    private String content;

    private Integer seq;
}
