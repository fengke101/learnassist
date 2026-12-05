package com.learnassist.support.ai.generate;

import com.learnassist.support.llm.ResolvedEndpoint;

import java.util.List;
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

    /** 生成请求 */
    record GenerateRequest(
            ResolvedEndpoint endpoint,
            String systemPrompt,
            String userPrompt,
            double temperature,
            int maxTokens
    ) {
    }

    /** 用量统计 */
    record Usage(int promptTokens, int completionTokens) {
        public int total() {
            return promptTokens + completionTokens;
        }
    }
}
