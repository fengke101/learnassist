package com.learnassist.support.ai.generate;

import com.learnassist.support.ai.tool.ToolCall;
import com.learnassist.support.llm.ResolvedEndpoint;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 生成层接口。默认实现是自研 SSE 客户端，可替换成 Spring AI / LangChain4j。
 *
 * <p>为什么默认不用 Spring AI 2.1：它的底层换成了 OpenAI 官方 Java SDK
 * （{@code com.openai.client.OpenAIClient}），{@code OpenAiApi} 类已不存在，
 * 而我们要支持的是"用户自填 baseUrl 的任意 OpenAI 兼容厂商"，
 * 直接发 HTTP 更可控，也不受框架小版本变动影响。
 */
public interface ChatGenerator {

    String name();

    /**
     * 流式生成。
     *
     * @param request  请求
     * @param onDelta  每收到一段文本回调一次
     * @param onFinish 正常结束回调，带用量统计
     */
    void stream(GenerateRequest request, Consumer<String> onDelta, Consumer<Usage> onFinish);

    /**
     * 带工具调用的流式生成。
     *
     * <p>默认抛"不支持"——不是所有实现都要支持工具（Spring AI 那套工具 API 不一样），
     * 调用方接住这个异常降级成普通 {@link #stream} 即可，不该让整轮对话失败。
     *
     * @param onDelta   文本增量
     * @param onToolCall 模型每请求调用一个工具就回调一次，用于前端展示"正在翻查资料"
     */
    default ToolStreamResult streamWithTools(ToolStreamRequest request,
                                             Consumer<String> onDelta,
                                             Consumer<ToolCall> onToolCall) {
        throw new UnsupportedOperationException(name() + " 这一实现不支持工具调用");
    }

    /**
     * 工具流请求。
     *
     * <p>和 {@link GenerateRequest} 的区别是它带**完整 messages**——工具循环里
     * 要把 assistant 的 tool_calls 消息和 tool 的结果消息都原样带回去，
     * 光靠 systemPrompt + userPrompt 拼不出来。
     */
    record ToolStreamRequest(
            ResolvedEndpoint endpoint,
            List<Map<String, Object>> messages,
            double temperature,
            int maxTokens,
            List<Map<String, Object>> tools,
            /** 思考强度 AUTO / OFF / HIGH / MAX（null = AUTO） */
            String thinkingLevel
    ) {
        public ToolStreamRequest(ResolvedEndpoint endpoint, List<Map<String, Object>> messages,
                                 double temperature, int maxTokens, List<Map<String, Object>> tools) {
            this(endpoint, messages, temperature, maxTokens, tools, null);
        }
    }

    /** 工具流结果：本次文本 + 模型想调用的工具 */
    record ToolStreamResult(String text, List<ToolCall> toolCalls, Usage usage) {
        public boolean hasToolCalls() {
            return toolCalls != null && !toolCalls.isEmpty();
        }
    }

    /** 生成请求 */
    record GenerateRequest(
            ResolvedEndpoint endpoint,
            String systemPrompt,
            String userPrompt,
            double temperature,
            int maxTokens,
            /** 思考强度 AUTO / OFF / HIGH / MAX（null = AUTO） */
            String thinkingLevel
    ) {
        public GenerateRequest(ResolvedEndpoint endpoint, String systemPrompt, String userPrompt,
                               double temperature, int maxTokens) {
            this(endpoint, systemPrompt, userPrompt, temperature, maxTokens, null);
        }
    }

    /**
     * 用量统计 + 上游结束原因。
     *
     * @param finishReason 上游 finish_reason（stop / length / tool_calls …）；未拿到时为 null。
     *                     length 表示回答达到 max_tokens 上限被截断。
     */
    record Usage(int promptTokens, int completionTokens, String finishReason) {
        public Usage(int promptTokens, int completionTokens) {
            this(promptTokens, completionTokens, null);
        }

        public int total() {
            return promptTokens + completionTokens;
        }

        public boolean truncated() {
            return "length".equalsIgnoreCase(finishReason);
        }
    }
}
