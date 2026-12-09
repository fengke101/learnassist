package com.learnassist.model.dto;

import lombok.Data;

@Data
public class CreateDocumentDTO {
    private String title;
    private Long courseId;
}
