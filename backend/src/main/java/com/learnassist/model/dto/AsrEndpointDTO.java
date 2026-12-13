package com.learnassist.model.dto;

import lombok.Data;

/** 设置页「语音识别」提交的端点，留空表示清空配置 */
@Data
public class AsrEndpointDTO {

    /** 外部 ASR 服务的 URL，形如 https://host/asr */
    private String endpoint;
}
