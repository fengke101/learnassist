package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ResetCodeDTO {

    @NotBlank(message = "请填写用户名或邮箱")
    private String target;
}
