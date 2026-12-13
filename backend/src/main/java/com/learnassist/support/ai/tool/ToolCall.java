package com.learnassist.support.ai.tool;

/**
 * 模型请求调用某个工具。
 *
 * @param id        模型给的调用 id，回传结果时必须带上，否则模型对不上是哪次调用
 * @param name      工具名
 * @param arguments 参数，JSON 字符串原样保留——模型经常输出不规整的 JSON，先存着后面再解析
 */
public record ToolCall(String id, String name, String arguments) {
}
