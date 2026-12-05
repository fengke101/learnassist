package com.learnassist.model.vo;

import lombok.Data;

/** 会话（字段对齐前端 Conversation 类型） */
@Data
public class ConversationVO {

    private Long id;
    private String title;
    /** 关联文档标题，可为空 */
    private String sourceDoc;
    /** 展示用相对时间 */
    private String updatedAt;
    /** today / yesterday / earlier */
    private String group;
}
