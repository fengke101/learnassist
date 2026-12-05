package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 拉取模型列表的入参：还没保存的表单也能用 */
@Data
public class ListModelsDTO {

    @NotBlank(message = "Base URL 不能为空")
    private String baseUrl;

    private String apiKey;

    /** 可选：指定厂商，不传则按 OpenAI 兼容协议处理 */
    private String providerCode;
}
