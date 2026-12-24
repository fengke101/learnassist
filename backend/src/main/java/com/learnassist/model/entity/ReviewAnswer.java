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

    /** 文本作答（填空/简答/论述/算法）的原始输入；选择题/多选题的字母串在 chosenKey */
    private String answerText;

    /** 主观题（简答/论述/算法）AI 判分得分 0~100；客观题留空 */
    private Integer score;

    /** 主观题 AI 判分评语；客观题留空 */
    private String feedback;

    private OffsetDateTime answeredAt;
}
