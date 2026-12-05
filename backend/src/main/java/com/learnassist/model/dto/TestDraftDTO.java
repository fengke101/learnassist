package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 用未保存的表单测试连接 */
@Data
public class TestDraftDTO {

    @NotBlank(message = "Base URL 不能为空")
    private String baseUrl;

    private String apiKey;

    private String model;

    private String providerCode;
}
