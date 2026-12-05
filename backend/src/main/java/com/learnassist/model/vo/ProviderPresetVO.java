package com.learnassist.model.vo;

import lombok.Data;

import java.util.List;

/** 厂商预设，前端选择厂商卡片时用 */
@Data
public class ProviderPresetVO {

    private String key;
    private String name;
    private String baseUrl;
    private String protocol;
    private List<String> chatModels;
    private List<String> embedModels;
}
