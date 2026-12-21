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

    /** 题型：SINGLE / MULTI / JUDGE / FILL / SHORT（旧数据默认 SINGLE） */
    private String type;

    /** 题干 */
    private String stem;

    /** 正确答案选项标识 */
    private String correctKey;

    /** 填空/简答的参考答案（选择题/判断题用 correctKey） */
    private String answerText;

    /** 解析 */
    private String explanation;

    /** 来源：GENERATED=模型按资料生成（可换一题）；SEED=早期固定演示题 */
    private String origin;

    private OffsetDateTime createdAt;
}
