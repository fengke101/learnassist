package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResetPasswordDTO {

    @NotBlank
    private String target;

    @NotBlank(message = "验证码不能为空")
    private String code;

    @NotBlank
    @Size(min = 6, message = "新密码至少 6 位")
    private String password;
}
