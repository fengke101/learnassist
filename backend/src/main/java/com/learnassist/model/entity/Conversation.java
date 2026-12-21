package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 会话（对应 conversation）。 */
@Data
@TableName("conversation")
public class Conversation {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String title;

    private Long sourceDocumentId;

    /** 所属课程（课程·对话组）；为空表示未归课程 */
    private Long courseId;

    private Integer messageCount;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
