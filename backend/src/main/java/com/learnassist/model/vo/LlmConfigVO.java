package com.learnassist.model.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/** 返回给前端的模型链接（不含明文 Key） */
@Data
public class LlmConfigVO {

    private Long id;
    private String name;
    private String scope;
    private String baseUrl;
    /** 掩码，如 sk-****9f2a */
    private String apiKeyMasked;
    /** 默认模型（兼容旧字段；= models 中 isDefault 的那个） */
    private String model;
    /** 这条链接下的全部模型 */
    private List<ModelVO> models;
    private Integer dim;
    private Boolean isDefault;
    /** 该端点关联的厂商 code */
    private String providerCode;
    private Map<String, Object> extraParams;

    @Data
    public static class ModelVO {
        private String model;
        private Boolean vision;
        private Boolean isDefault;
    }
}
