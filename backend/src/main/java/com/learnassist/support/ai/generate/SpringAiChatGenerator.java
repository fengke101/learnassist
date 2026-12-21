package com.learnassist.support.ai.generate;

import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.part.MessagePart;
import org.springframework.ai.chat.messages.part.TextPart;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 基于 <b>Spring AI</b> 的流式生成器（默认实现）。
 *
 * <p>用 {@code spring-ai-deepseek} 的 {@link DeepSeekApi} 而不是
 * {@code spring-ai-openai}：后者在 Spring AI 2.x 把底层换成了 OpenAI 官方 SDK
 * （{@code com.openai.client.OpenAIClient}），构造方式与文档不符；
 * 而 DeepSeek 模块保留了 Spring AI 自己的 Api 抽象，
 * 可以用 builder 直接指定 baseUrl 与 apiKey，正好匹配"用户自带端点"的场景。
 *
 * <p>DeepSeek 协议本身是 OpenAI 兼容的，所以同一个 Api 也能指向
 * 通义 / 智谱 / Moonshot / 硅基流动 / Ollama 这些兼容端点。
 */
@Slf4j
@Primary
@Component
public class SpringAiChatGenerator implements ChatGenerator {

    /** 端点参数可能频繁微调，模型对象按 endpointId+modelKey 缓存，避免每次重建连接池 */
    private final Map<String, DeepSeekChatModel> modelCache = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "spring-ai";
    }

    @Override
    public void stream(GenerateRequest req, Consumer<String> onDelta, Consumer<Usage> onFinish) {
        ResolvedEndpoint ep = req.endpoint();
        DeepSeekChatModel model = modelCache.computeIfAbsent(cacheKey(ep), k -> buildModel(ep));

        Prompt prompt = new Prompt(buildMessages(req), buildOptions(req));

        AtomicInteger completion = new AtomicInteger();
        AtomicInteger chunks = new AtomicInteger();
        try {
            model.stream(prompt)
                    .doOnNext(resp -> {
                        chunks.incrementAndGet();
                        String text = extractText(resp);
                        if (chunks.get() == 1) {
                            log.debug("首个 chunk 文本 = {}", text);
                        }
                        if (text != null && !text.isEmpty()) {
                            completion.addAndGet(text.length());
                            onDelta.accept(text);
                        }
                    })
                    .doOnComplete(() -> log.info("流结束，共 {} 个 chunk，累计 {} 字符", chunks.get(), completion.get()))
                    .blockLast();
        } catch (Exception e) {
            log.error("Spring AI 生成失败 {}", ep.describe(), e);
            throw new com.learnassist.support.llm.adapter.LlmCallException(
                    502, "生成失败：" + e.getMessage());
        } finally {
            // Spring AI 的流式响应一般不回带 usage，按字符数粗估
            onFinish.accept(new Usage(0, completion.get()));
        }
    }

    private DeepSeekChatModel buildModel(ResolvedEndpoint ep) {
        DeepSeekApi api = DeepSeekApi.builder()
                .baseUrl(ep.baseUrl())
                .apiKey(ep.apiKey())
                .build();
        return DeepSeekChatModel.builder()
                .deepSeekApi(api)
                .options(baseOptions(ep))
                .build();
    }

    private DeepSeekChatOptions baseOptions(ResolvedEndpoint ep) {
        return DeepSeekChatOptions.builder()
                .model(ep.modelKey())
                .temperature(ep.num("temperature", 0.7))
                .maxTokens(ep.intVal("max_tokens", 1024))
                .build();
    }

    /** 每次请求可以覆盖温度、长度与思考强度，其余参数走模型默认值 */
    private DeepSeekChatOptions buildOptions(GenerateRequest req) {
        DeepSeekChatOptions.Builder b = DeepSeekChatOptions.builder()
                .model(req.endpoint().modelKey())
                .temperature(req.temperature())
                .maxTokens(req.maxTokens());
        String lvl = req.thinkingLevel() == null ? "AUTO" : req.thinkingLevel().trim().toUpperCase();
        switch (lvl) {
            case "OFF" -> b.disableThinking();
            case "HIGH" -> b.enableThinking().reasoningEffortHigh();
            case "MAX" -> b.enableThinking().reasoningEffortMax();
            default -> {
                // AUTO：不传思考参数，交给模型默认
            }
        }
        return b.build();
    }

    private List<org.springframework.ai.chat.messages.Message> buildMessages(GenerateRequest req) {
        List<org.springframework.ai.chat.messages.Message> list = new ArrayList<>(2);
        if (req.systemPrompt() != null && !req.systemPrompt().isBlank()) {
            list.add(new SystemMessage(req.systemPrompt()));
        }
        list.add(new UserMessage(req.userPrompt()));
        return list;
    }

    /**
     * 从 ChatResponse 里取文本。
     *
     * <p>Spring AI 的 result.output.text 在不同版本里有 getText() / getContent() 两种名字，
     * 这里用反射兜底，避免因为小版本升级而编译不过。
     */
    /**
     * 从 ChatResponse 里取文本。
     *
     * <p>Spring AI 2.1 把消息内容改成了 parts 结构：
     * 流式响应的 {@code getText()} 常常是空，真正的内容在
     * {@code getParts()} 的 TextPart 里。两处都要看。
     */
    private String extractText(ChatResponse resp) {
        if (resp == null || resp.getResult() == null) {
            return null;
        }
        AssistantMessage msg = resp.getResult().getOutput();
        if (msg == null) {
            return null;
        }

        String text = msg.getText();
        if (text != null && !text.isEmpty()) {
            return text;
        }

        StringBuilder sb = new StringBuilder();
        List<MessagePart> parts = msg.getParts();
        if (parts != null) {
            for (MessagePart p : parts) {
                if (p instanceof TextPart tp && tp.text() != null) {
                    sb.append(tp.text());
                }
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private String cacheKey(ResolvedEndpoint ep) {
        return ep.id() + "|" + ep.modelKey();
    }
}
