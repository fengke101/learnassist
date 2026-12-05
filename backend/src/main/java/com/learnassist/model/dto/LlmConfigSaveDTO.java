package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/** 新建或更新一套模型配置的入参 */
@Data
public class LlmConfigSaveDTO {

    @NotBlank(message = "给这套配置起个名字")
    private String name;

    /** CHAT / EMBED / ASR */
    private String scope;

    @NotBlank(message = "Base URL 不能为空")
    private String baseUrl;

    /** 更新时留空表示不改 */
    private String apiKey;

    private String model;

    private Integer dim;

    private Boolean isDefault;

    /** 自定义请求参数 */
    private Map<String, Object> extraParams;
}
