package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 新建或更新一条「链接」配置的入参。
 *
 * <p>一条链接 = baseUrl + API Key（+ 用途 scope）；同一链接下可以挂多个模型（modelItems），
 * 并指定其中一个为默认模型（defaultModel）。旧的单模型字段 model 仍兼容（等价于只传一个模型）。
 */
@Data
public class LlmConfigSaveDTO {

    @NotBlank(message = "给这套配置起个名字")
    private String name;

    /** CHAT / EMBED / ASR / OCR */
    private String scope;

    @NotBlank(message = "Base URL 不能为空")
    private String baseUrl;

    /** 更新时留空表示不改 */
    private String apiKey;

    /** 旧接口的单模型字段；新接口请用 modelItems + defaultModel */
    private String model;

    /** 这条链接下的全部模型（可多个）；null = 更新时不动现有模型列表 */
    private List<ModelItem> modelItems;

    /** 默认模型（必须是 modelItems 之一；空则沿用原默认，没有就取第一个） */
    private String defaultModel;

    private Integer dim;

    private Boolean isDefault;

    /** 自定义请求参数 */
    private Map<String, Object> extraParams;

    @Data
    public static class ModelItem {
        private String model;
        /** 是否支持直接识图；null = 按模型能力字典自动判断 */
        private Boolean vision;
    }
}
