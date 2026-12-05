package com.learnassist.model.dto;

import lombok.Data;

/** 新建会话入参 */
@Data
public class CreateConversationDTO {
    private String title;
    private Long sourceDocumentId;
}
