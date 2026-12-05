package com.learnassist.model.vo;

import lombok.Data;

import java.util.Map;

/** 返回给前端的模型配置（不含明文 Key） */
@Data
public class LlmConfigVO {

    private Long id;
    private String name;
    private String scope;
    private String baseUrl;
    /** 掩码，如 sk-****9f2a */
    private String apiKeyMasked;
    private String model;
    private Integer dim;
    private Boolean isDefault;
    /** 该端点关联的厂商 code */
    private String providerCode;
    private Map<String, Object> extraParams;
}
