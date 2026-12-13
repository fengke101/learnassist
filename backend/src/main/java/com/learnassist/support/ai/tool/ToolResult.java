package com.learnassist.support.ai.tool;

/**
 * 工具执行结果，会被塞回对话历史交给模型继续推理。
 *
 * @param callId  对应 {@link ToolCall#id()}
 * @param content 结果文本。失败时也要返回一句人话，不要抛异常中断整轮对话
 */
public record ToolResult(String callId, String content) {
}
