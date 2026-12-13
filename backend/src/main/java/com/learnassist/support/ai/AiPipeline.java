package com.learnassist.support.ai;

import com.learnassist.support.ai.cite.Citation;
import com.learnassist.support.ai.cite.CitationExtractor;
import com.learnassist.support.ai.generate.ChatGenerator;
import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.intent.IntentClassifier;
import com.learnassist.support.ai.intervention.RuleChainPolicy;
import com.learnassist.support.ai.prompt.AssembledPrompt;
import com.learnassist.support.ai.prompt.PromptAssembler;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import com.learnassist.support.ai.retrieve.Retriever;
import com.learnassist.support.ai.tool.ToolCall;
import com.learnassist.support.ai.tool.ToolRegistry;
import com.learnassist.support.ai.tool.ToolResult;
import com.learnassist.support.ai.tool.ToolSpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * AI 管线编排器。
 *
 * <p>七个阶段串起来：
 * <pre>
 *   意图识别 → 检索 → 重排(省略) → 干预判定 → 提示组装 → 生成 → 引用归因
 * </pre>
 *
 * <p>每一段都是可替换的接口实现，本类只负责按顺序调用。
 * 任何一段失败都不让整条回答挂掉——见各段的降级逻辑。
 */
@Slf4j
@Component
public class AiPipeline {

    private static final int TOP_K = 5;
    private static final double DEFAULT_TEMPERATURE = 0.7;
    private static final int DEFAULT_MAX_TOKENS = 1024;

    /**
     * 工具循环最多几轮。
     *
     * <p>定 3 而不是更多：每一轮都是一次完整模型调用，学生等不起；
     * 而且实测超过 3 轮还没收敛，多半是模型在瞎调，继续给它机会只会更糟。
     */
    private static final int MAX_TOOL_ROUNDS = 3;

    private final IntentClassifier intentClassifier;
    private final Retriever retriever;
    private final RuleChainPolicy interventionPolicy;
    private final PromptAssembler promptAssembler;
    private final ChatGenerator generator;
    private final CitationExtractor citationExtractor;
    private final ToolRegistry toolRegistry;

    public AiPipeline(IntentClassifier intentClassifier,
                      Retriever retriever,
                      RuleChainPolicy interventionPolicy,
                      PromptAssembler promptAssembler,
                      ChatGenerator generator,
                      CitationExtractor citationExtractor,
                      ToolRegistry toolRegistry) {
        this.intentClassifier = intentClassifier;
        this.retriever = retriever;
        this.interventionPolicy = interventionPolicy;
        this.promptAssembler = promptAssembler;
        this.generator = generator;
        this.citationExtractor = citationExtractor;
        this.toolRegistry = toolRegistry;
        org.slf4j.LoggerFactory.getLogger(AiPipeline.class)
                .info("AI 管线就绪，生成器 = {}（{}）", generator.name(),
                        generator.getClass().getSimpleName());
    }

    /**
     * 跑一次完整管线。
     *
     * @param ctx     上下文，需预先设置 userId / question / endpoint / history
     * @param onDelta 流式回调，可为 null
     */
    public PipelineResult run(PipelineContext ctx, Consumer<String> onDelta) {
        return run(ctx, onDelta, null);
    }

    /**
     * @param onTool 模型每请求调用一个工具回调一次，用于前端显示"正在翻查资料"。
     *               可以为 null（非流式调用方不关心）。
     */
    public PipelineResult run(PipelineContext ctx, Consumer<String> onDelta,
                              Consumer<String> onTool) {
        long start = System.currentTimeMillis();

        if (ctx.getEndpoint() == null) {
            throw new com.learnassist.common.exception.BizException(
                    com.learnassist.common.exception.ErrorCode.LLM_NOT_CONFIGURED,
                    "还没有配置可用的模型，请先到设置页添加");
        }

        // ① 意图
        ctx.setIntent(intentClassifier.classify(ctx));

        // ② 检索：闲聊不检索，省一次查询
        List<RetrievalHit> hits = ctx.getIntent() == Intent.SMALL_TALK
                ? List.of()
                : retriever.retrieve(ctx, TOP_K);
        ctx.setHits(hits);

        // ③ 干预判定：预设 > 用户手选 > 规则链
        if (ctx.getPresetHelpLevel() != null && !"AUTO".equals(ctx.getPresetHelpLevel())) {
            ctx.setDecision(HelpDecision.of(
                    ctx.getPresetHelpLevel(),
                    "PRESET:" + (ctx.getPresetName() == null ? "custom" : ctx.getPresetName()),
                    "已按预设「" + ctx.getPresetName() + "」调整帮助强度"));
        } else {
            ctx.setDecision(resolveLevel(ctx));
        }

        // ④ 提示组装
        AssembledPrompt prompt = promptAssembler.assemble(ctx);
        ctx.setPrompt(prompt);

        // ⑤ 生成（流式 + 工具循环）
        int[] usage = new int[2];
        String answer = generate(ctx, prompt, onDelta, onTool, usage);

        // ⑥ 引用归因
        List<Citation> citations = citationExtractor.extract(answer, hits);

        int latency = (int) (System.currentTimeMillis() - start);
        log.info("管线完成 intent={} level={} rule={} hits={} citations={} tokens={}/{} {}ms",
                ctx.getIntent(), ctx.getDecision().getLevel(), ctx.getDecision().getRuleHit(),
                hits.size(), citations.size(), usage[0], usage[1], latency);

        return new PipelineResult(answer, citations, ctx.getDecision(),
                usage[0], usage[1], latency);
    }

    /**
     * 生成，必要时带工具循环。
     *
     * <p>走法：先按「system + user」发起一次生成。模型如果只是正常回答就结束；
     * 如果它请求调用工具，就执行工具、把结果作为 tool 消息塞回历史，再发起下一次。
     * 最多 {@link #MAX_TOOL_ROUNDS} 轮。
     *
     * <p>中间轮次的文本也推给前端——模型通常会说"我先翻一下资料"，
     * 学生看着比干等强。但只有**最后一轮**的文本算最终答案，进引用归因和落库。
     */
    private String generate(PipelineContext ctx, AssembledPrompt prompt,
                            Consumer<String> onDelta, Consumer<String> onTool, int[] usage) {

        if (toolRegistry.isEmpty()) {
            return plainGenerate(ctx, prompt, onDelta, usage);
        }

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", prompt.system()));
        messages.add(Map.of("role", "user", "content", prompt.user()));

        List<Map<String, Object>> tools = toolRegistry.specs().stream()
                .map(ToolSpec::toFunctionDefinition).toList();

        StringBuilder finalAnswer = new StringBuilder();

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            StringBuilder roundText = new StringBuilder();
            ChatGenerator.ToolStreamResult result;
            try {
                result = generator.streamWithTools(
                        new ChatGenerator.ToolStreamRequest(
                                ctx.getEndpoint(), messages,
                                temperature(ctx), maxTokens(ctx), tools),
                        delta -> {
                            roundText.append(delta);
                            if (onDelta != null) {
                                onDelta.accept(delta);
                            }
                        },
                        call -> {
                            log.info("模型请求调用工具 {}，参数 {}", call.name(), call.arguments());
                            if (onTool != null) {
                                onTool.accept(call.name());
                            }
                        });
            } catch (UnsupportedOperationException e) {
                // 当前生成器不支持工具调用，退回普通生成，不能让整轮回答失败
                log.debug("生成器 {} 不支持工具，降级", generator.name());
                return plainGenerate(ctx, prompt, onDelta, usage);
            }

            if (result.usage() != null) {
                usage[0] += result.usage().promptTokens();
                usage[1] += result.usage().completionTokens();
            }

            if (!result.hasToolCalls()) {
                finalAnswer.append(roundText);
                break;
            }

            log.info("第 {} 轮：模型请求 {} 个工具", round + 1, result.toolCalls().size());

            // assistant 的 tool_calls 消息必须原样带回去，否则模型对不上调用 id
            messages.add(assistantToolCallMessage(roundText.toString(), result.toolCalls()));

            for (ToolCall call : result.toolCalls()) {
                ToolResult tr = toolRegistry.execute(call, ctx);
                Map<String, Object> toolMsg = new LinkedHashMap<>();
                toolMsg.put("role", "tool");
                toolMsg.put("tool_call_id", tr.callId());
                toolMsg.put("content", tr.content());
                messages.add(toolMsg);
            }
        }

        return finalAnswer.toString();
    }

    /** 把这一轮的文本和 tool_calls 组装成 assistant 消息 */
    private Map<String, Object> assistantToolCallMessage(String text, List<ToolCall> calls) {
        List<Map<String, Object>> callNodes = calls.stream().map(c -> {
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", c.name());
            fn.put("arguments", c.arguments());

            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", c.id());
            node.put("type", "function");
            node.put("function", fn);
            return node;
        }).toList();

        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", "assistant");
        msg.put("content", text == null || text.isBlank() ? null : text);
        msg.put("tool_calls", callNodes);
        return msg;
    }

    /** 不带工具的普通生成，原来的那条路径 */
    private String plainGenerate(PipelineContext ctx, AssembledPrompt prompt,
                                 Consumer<String> onDelta, int[] usage) {
        StringBuilder buf = new StringBuilder();
        var req = new ChatGenerator.GenerateRequest(
                ctx.getEndpoint(), prompt.system(), prompt.user(),
                temperature(ctx), maxTokens(ctx));

        generator.stream(req, delta -> {
            buf.append(delta);
            if (onDelta != null) {
                onDelta.accept(delta);
            }
        }, u -> {
            usage[0] = u.promptTokens();
            usage[1] = u.completionTokens();
        });
        return buf.toString();
    }

    /**
     * 没被预设固定时，用户手选与规则链谁说了算。
     *
     * <p>规则只允许把帮助强度往「更少」的方向调——这正是产品的立意：学生该自己
     * 思考的时候，系统主动降低帮助。反过来说，用户主动选了「引导思考」，规则就
     * 不该擅自加码成「直接解答」。
     *
     * <p>唯一例外是用户当场明确要答案（ASKED_FOR_ANSWER），那是此刻的明确表态，
     * 优先级高于滑块上先前的偏好。
     */
    private HelpDecision resolveLevel(PipelineContext ctx) {
        HelpDecision auto = interventionPolicy.decide(ctx);
        String user = ctx.getUserHelpLevel();
        if (user == null || user.isBlank() || "AUTO".equals(user)) {
            return auto;
        }
        if ("ASKED_FOR_ANSWER".equals(auto.getRuleHit())) {
            return auto;
        }
        int autoRank = rank(auto.getLevel());
        int userRank = rank(user);

        // 规则比用户要的更保守：采纳规则，但得说清为什么比他要的少
        if (autoRank > userRank) {
            return HelpDecision.of(auto.getLevel(), auto.getRuleHit(),
                    auto.getReason() + "（你选的是" + label(user) + "，这次先少给一点）");
        }
        // 同级时用规则的，它带着「你已经问了几次」这类说明，比「按你选的」有信息量
        if (autoRank == userRank) {
            return auto;
        }
        return HelpDecision.of(user, "USER_CHOICE", "按你选的帮助强度来");
    }

    /** 给用户看的强度名，reason 里要用 */
    private static String label(String level) {
        return switch (level == null ? "" : level) {
            case "L1" -> "直接解答";
            case "L3" -> "引导思考";
            default -> "给提示";
        };
    }

    /** L1 给得最多，L3 给得最少；数字越大越保守 */
    private static int rank(String level) {
        return switch (level == null ? "" : level) {
            case "L1" -> 1;
            case "L3" -> 3;
            default -> 2;
        };
    }

    private double temperature(PipelineContext ctx) {
        return ctx.getEndpoint().num("temperature", DEFAULT_TEMPERATURE);
    }

    private int maxTokens(PipelineContext ctx) {
        return ctx.getEndpoint().intVal("max_tokens", DEFAULT_MAX_TOKENS);
    }
}
