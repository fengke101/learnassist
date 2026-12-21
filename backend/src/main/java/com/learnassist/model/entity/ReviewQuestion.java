package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 对应 review_question */
@Data
@TableName("review_question")
public class ReviewQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long reviewItemId;

    /** 题干 */
    private String stem;

    /** 正确答案选项标识 */
    private String correctKey;

    /** 解析 */
    private String explanation;

    /** 来源：GENERATED=模型按资料生成（可换一题）；SEED=早期固定演示题 */
    private String origin;

    private OffsetDateTime createdAt;
}
