package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.learnassist.config.mybatis.JsonbTypeHandler;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.Map;

/** 出卷生成的试卷（exam_paper） */
@Data
@TableName(value = "exam_paper", autoResultMap = true)
public class ExamPaper {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    private String title;

    /** 参考试卷名称（没提供时为空） */
    private String referenceTitle;

    /** 出卷配置与统计：typeCounts / durationMinutes / questionCount / totalScore / failed */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> blueprint;

    /** 结构化题目：{sections:[...]} */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private Map<String, Object> paperJson;

    /** 试卷 Markdown（不含答案） */
    private String content;

    /** 参考答案与解析 Markdown */
    private String answerContent;

    private OffsetDateTime createdAt;
}
