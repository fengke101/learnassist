package com.learnassist.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/** 发送消息入参 */
@Data
public class SendMessageDTO {

    @NotBlank(message = "消息不能为空")
    private String content;

    /** 用户手动指定的帮助强度，可为空（由规则链决定） */
    private String helpLevel;

    /** 选中的预设。为空表示不套预设，完全交给规则链 */
    private Long presetId;

    /** 浏览器端本地语义模型（MiniLM）算好的查询向量，384 维；本地语义检索模式才带 */
    private List<Float> queryVector;

    /** 对话页选择的「链接」(llm_endpoint.id，scope=CHAT)；空 = 用户默认链接 */
    private Long endpointId;

    /** 对话页选的模型名（须属于 endpointId 对应链接；空 = 该链接的默认模型） */
    private String modelKey;

    /** 思考强度：AUTO / OFF / HIGH / MAX；空 = AUTO */
    private String thinkingLevel;
}
