package com.learnassist.support.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.support.ai.cite.Citation;
import com.learnassist.support.ai.cite.CitationExtractor;
import com.learnassist.support.ai.generate.ChatGenerator;
import com.learnassist.support.ai.generate.SseChatGenerator;
import com.learnassist.support.ai.intent.Intent;
import com.learnassist.support.ai.intent.IntentClassifier;
import com.learnassist.support.ai.intervention.RuleChainPolicy;
import com.learnassist.support.ai.preflight.Plan;
import com.learnassist.support.ai.preflight.Planner;
import com.learnassist.support.ai.preflight.PromptOptimizer;
import com.learnassist.support.ai.prompt.AssembledPrompt;
import com.learnassist.support.ai.prompt.PromptAssembler;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import com.learnassist.support.ai.retrieve.Retriever;
import com.learnassist.support.ai.tool.ToolAction;
import com.learnassist.support.ai.tool.ToolCall;
import com.learnassist.support.ai.tool.ToolRegistry;
import com.learnassist.support.ai.tool.ToolResult;
import com.learnassist.support.ai.tool.ToolSpec;
import com.learnassist.support.llm.ResolvedEndpoint;
import com.learnassist.support.llm.adapter.LlmCallException;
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
 * <p>整套阶段串起来：
 * <pre>
 *   意图识别 → 提示词优化(预生成) → 检索 → 生成前计划(预生成) → 干预判定 → 提示组装 → 生成(带工具循环) → 引用归因
 * </pre>
 *
 * <p>预生成的两段（提示词优化、计划）都是「增强不是依赖」：模型调用/解析失败就按原话、
 * 默认计划继续跑，不能让整轮回答挂掉。讨提示（hint）场景跳过预生成（{@code skipPreflight}）。
 *
 * <p>工具循环走 {@link SseChatGenerator} 的 OpenAI 兼容流式通道（原生支持 tool_calls 分片协议）；
 * 主生成仍用注入的 {@link ChatGenerator}（默认 Spring AI）。工具通道不可用时回退普通生成。
 */
@Slf4j
@Component
public class AiPipeline {

    private static final int TOP_K = 5;
    private static final double DEFAULT_TEMPERATURE = 0.7;
    private static final int DEFAULT_MAX_TOKENS = 4096;
    /** 思考模式（DeepSeek 自动/显式开启）隐藏推理占用的预算头寸 */
    private static final int THINKING_HEADROOM_TOKENS = 2048;
    private static final int MAX_CONTINUATIONS = 2;
    private static final ObjectMapper MAPPER = new ObjectMapper();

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
    private final SseChatGenerator toolGenerator;
    private final CitationExtractor citationExtractor;
    private final ToolRegistry toolRegistry;
    private final PromptOptimizer promptOptimizer;
    private final Planner planner;

    public AiPipeline(IntentClassifier intentClassifier,
                      Retriever retriever,
                      RuleChainPolicy interventionPolicy,
                      PromptAssembler promptAssembler,
                      ChatGenerator generator,
                      SseChatGenerator toolGenerator,
                      CitationExtractor citationExtractor,
                      ToolRegistry toolRegistry,
                      PromptOptimizer promptOptimizer,
                      Planner planner) {
        this.intentClassifier = intentClassifier;
        this.retriever = retriever;
        this.interventionPolicy = interventionPolicy;
        this.promptAssembler = promptAssembler;
        this.generator = generator;
        this.toolGenerator = toolGenerator;
        this.citationExtractor = citationExtractor;
        this.toolRegistry = toolRegistry;
        this.promptOptimizer = promptOptimizer;
        this.planner = planner;
        org.slf4j.LoggerFactory.getLogger(AiPipeline.class)
                .info("AI 管线就绪，生成器 = {}（{}），工具 {} 个，预生成（提示词优化+计划）已启用",
                        generator.name(), generator.getClass().getSimpleName(), toolRegistry.specs().size());
    }

    /**
     * 跑一次完整管线。
     *
     * @param ctx     上下文，需预先设置 userId / question / endpoint / history
     * @param onDelta 流式回调，可为 null
     */
    public PipelineResult run(PipelineContext ctx, Consumer<String> onDelta) {
        return run(ctx, onDelta, null, null);
    }

    /**
     * @param onTool 模型每请求调用一个工具回调一次（参数是工具名），用于前端显示"正在翻查资料"。
     *               可以为 null（非流式调用方不关心）。
     */
    public PipelineResult run(PipelineContext ctx, Consumer<String> onDelta,
                              Consumer<String> onTool) {
        return run(ctx, onDelta, onTool, null);
    }

    /**
     * @param onAiEvent 预生成/计划/操作事件的 JSON 回调（SSE 的 ai 事件）：
     *                  {"type":"phase","stage":"optimize","label":"正在优化你的提问…"}
     *                  {"type":"plan","plan":{...}}
     *                  {"type":"action","name":"create_todos","label":"…","summary":"…","artifactIds":[…]}
     *                  可以为 null。
     */
    public PipelineResult run(PipelineContext ctx, Consumer<String> onDelta,
                              Consumer<String> onTool, Consumer<String> onAiEvent) {
        long start = System.currentTimeMillis();

        if (ctx.getEndpoint() == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                    "还没有配置可用的模型，请先到设置页添加");
        }

        // ⓪ 记录原话；意图用原话判——避免优化改写把「直接告诉我」这类字面线索洗掉
        ctx.setRawQuestion(ctx.getQuestion());
        ctx.setIntent(intentClassifier.classify(ctx));

        // ⓪.5 预生成·提示词优化：失败或跳过时沿用原话
        if (!ctx.isSkipPreflight()) {
            phase(onAiEvent, "optimize", "正在优化你的提问…");
            String optimized = promptOptimizer.optimize(ctx);
            if (optimized != null && !optimized.isBlank()) {
                ctx.setQuestion(optimized);
            }
            ctx.setOptimizedQuestion(ctx.getQuestion());
        }

        // ① 检索：闲聊不检索，省一次查询（用优化后的提问）
        if (!ctx.isSkipPreflight()) {
            phase(onAiEvent, "retrieve", "正在检索你的资料…");
        }
        List<RetrievalHit> hits = ctx.getIntent() == Intent.SMALL_TALK
                ? List.of()
                : retriever.retrieve(ctx, TOP_K);
        ctx.setHits(hits);

        // ② 预生成·回答计划（生成前）
        if (!ctx.isSkipPreflight()) {
            phase(onAiEvent, "plan", "正在制定回答计划…");
            Plan plan = planner.plan(ctx);
            ctx.setPlan(plan);
            emitPlan(onAiEvent, plan);
        }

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
        if (!ctx.isSkipPreflight()) {
            phase(onAiEvent, "generate", "正在生成回答…");
        }
        int[] usage = new int[2];
        String answer = generate(ctx, prompt, onDelta, onTool, onAiEvent, usage);

        // ⑥ 引用归因
        List<Citation> citations = citationExtractor.extract(answer, hits);

        int latency = (int) (System.currentTimeMillis() - start);
        log.info("管线完成 intent={} level={} rule={} hits={} citations={} tools={} tokens={}/{} {}ms",
                ctx.getIntent(), ctx.getDecision().getLevel(), ctx.getDecision().getRuleHit(),
                hits.size(), citations.size(), ctx.getToolTrace().size(), usage[0], usage[1], latency);

        return new PipelineResult(answer, citations, ctx.getDecision(),
                usage[0], usage[1], latency,
                ctx.getOptimizedQuestion(), ctx.getPlan(),
                List.copyOf(ctx.getToolTrace()), List.copyOf(ctx.getArtifactIds()));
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
     *
     * <p>工具通道（{@link SseChatGenerator}）不可用/失败且还没推出半截文字时，回退普通生成。
     */
    private String generate(PipelineContext ctx, AssembledPrompt prompt,
                            Consumer<String> onDelta, Consumer<String> onTool,
                            Consumer<String> onAiEvent, int[] usage) {

        if (toolRegistry.isEmpty()) {
            return plainGenerate(ctx, prompt, onDelta, usage);
        }

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", prompt.system()));
        messages.add(Map.of("role", "user", "content", prompt.user()));

        List<Map<String, Object>> tools = toolRegistry.specs().stream()
                .map(ToolSpec::toFunctionDefinition).toList();

        StringBuilder finalAnswer = new StringBuilder();
        boolean[] anyDelta = {false};
        String finishReason = null;

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            StringBuilder roundText = new StringBuilder();
            ChatGenerator.ToolStreamResult result;
            try {
                result = toolGenerator.streamWithTools(
                        new ChatGenerator.ToolStreamRequest(
                                ctx.getEndpoint(), messages,
                                temperature(ctx), maxTokens(ctx), tools, ctx.getThinkingLevel()),
                        delta -> {
                            roundText.append(delta);
                            anyDelta[0] = true;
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
                // 工具通道不支持：回退普通生成，不能让整轮回答失败
                log.debug("生成器 {} 不支持工具，降级", generator.name());
                if (anyDelta[0]) {
                    finalAnswer.append(roundText);
                    break;
                }
                return plainGenerate(ctx, prompt, onDelta, usage);
            } catch (LlmCallException e) {
                // 工具通道失败：已推了半截就收尾，否则用普通生成兜底
                log.warn("工具生成通道失败（http={}），回退普通生成：{}", e.getHttpStatus(), e.getMessage());
                if (anyDelta[0]) {
                    finalAnswer.append(roundText);
                    break;
                }
                return plainGenerate(ctx, prompt, onDelta, usage);
            }

            if (result.usage() != null) {
                usage[0] += result.usage().promptTokens();
                usage[1] += result.usage().completionTokens();
                finishReason = result.usage().finishReason();
            }

            if (!result.hasToolCalls()) {
                finalAnswer.append(roundText);
                break;
            }

            log.info("第 {} 轮：模型请求 {} 个工具", round + 1, result.toolCalls().size());

            // assistant 的 tool_calls 消息必须原样带回去，否则模型对不上调用 id
            messages.add(assistantToolCallMessage(roundText.toString(), result.toolCalls()));

            for (ToolCall call : result.toolCalls()) {
                int before = ctx.getToolTrace().size();
                ToolResult tr = toolRegistry.execute(call, ctx);
                // 工具自己写的足迹（有副作用/需要摘要的会写）；只读工具没有写就用一行摘要补上
                List<ToolAction> added = new ArrayList<>(
                        ctx.getToolTrace().subList(before, ctx.getToolTrace().size()));
                if (added.isEmpty()) {
                    ToolAction auto = new ToolAction(call.name(), toolRegistry.labelOf(call.name()),
                            briefResult(tr.content()));
                    ctx.addToolAction(auto);
                    added.add(auto);
                }
                for (ToolAction action : added) {
                    emitAction(onAiEvent, action);
                }

                Map<String, Object> toolMsg = new LinkedHashMap<>();
                toolMsg.put("role", "tool");
                toolMsg.put("tool_call_id", tr.callId());
                toolMsg.put("content", tr.content());
                messages.add(toolMsg);
            }
        }

        // 三轮都停在「请求工具」上：追加一次不带工具的收尾生成，避免最终回答为空
        if (finalAnswer.length() == 0) {
            log.warn("工具循环达到上限仍无最终回答，追加一次不带工具的收尾生成");
            try {
                ChatGenerator.ToolStreamResult tail = toolGenerator.streamWithTools(
                        new ChatGenerator.ToolStreamRequest(ctx.getEndpoint(), messages,
                                temperature(ctx), maxTokens(ctx), List.of(), ctx.getThinkingLevel()),
                        delta -> {
                            finalAnswer.append(delta);
                            if (onDelta != null) {
                                onDelta.accept(delta);
                            }
                        },
                        call -> { });
                if (tail.usage() != null) {
                    usage[0] += tail.usage().promptTokens();
                    usage[1] += tail.usage().completionTokens();
                    finishReason = tail.usage().finishReason();
                }
                if (finalAnswer.length() == 0 && tail.text() != null) {
                    finalAnswer.append(tail.text());
                }
            } catch (Exception e) {
                log.warn("工具循环收尾生成失败：{}", e.getMessage());
            }
        }

        // 回答因 max_tokens 上限被截断（finish_reason=length）：自动接着写，最多续写 2 次
        int continuations = 0;
        while ("length".equalsIgnoreCase(finishReason)
                && continuations < MAX_CONTINUATIONS && finalAnswer.length() > 0) {
            continuations++;
            List<Map<String, Object>> contMessages = new ArrayList<>(messages);
            contMessages.add(Map.of("role", "assistant", "content", finalAnswer.toString()));
            contMessages.add(Map.of("role", "user",
                    "content", "上一次回答因长度上限在句中被截断。请紧接着已写内容的最后一个字继续写，不要重复已写内容，不要重新开头，直接续写剩余部分。"));
            try {
                ChatGenerator.ToolStreamResult tail = toolGenerator.streamWithTools(
                        new ChatGenerator.ToolStreamRequest(ctx.getEndpoint(), contMessages,
                                temperature(ctx), maxTokens(ctx), List.of(), ctx.getThinkingLevel()),
                        delta -> {
                            finalAnswer.append(delta);
                            if (onDelta != null) {
                                onDelta.accept(delta);
                            }
                        },
                        call -> { });
                if (tail.usage() != null) {
                    usage[0] += tail.usage().promptTokens();
                    usage[1] += tail.usage().completionTokens();
                    finishReason = tail.usage().finishReason();
                } else {
                    finishReason = null;
                }
                log.info("回答被长度上限截断，已自动续写第 {} 次（finish={}）", continuations, finishReason);
            } catch (Exception e) {
                log.warn("自动续写失败：{}", e.getMessage());
                break;
            }
        }
        if ("length".equalsIgnoreCase(finishReason)) {
            finalAnswer.append("\n\n> （回答达到长度上限，自动续写后仍未写完，可发送「继续」让我接着写。）");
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
                temperature(ctx), maxTokens(ctx), ctx.getThinkingLevel());

        generator.stream(req, delta -> {
            buf.append(delta);
            if (onDelta != null) {
                onDelta.accept(delta);
            }
        }, u -> {
            usage[0] += u.promptTokens();
            usage[1] += u.completionTokens();
        });
        return buf.toString();
    }

    /* ==================== 事件推送 ==================== */

    private void phase(Consumer<String> onAiEvent, String stage, String label) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("type", "phase");
        ev.put("stage", stage);
        ev.put("label", label);
        emit(onAiEvent, ev);
    }

    private void emitPlan(Consumer<String> onAiEvent, Plan plan) {
        if (plan == null) {
            return;
        }
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("type", "plan");
        ev.put("plan", plan);
        emit(onAiEvent, ev);
    }

    private void emitAction(Consumer<String> onAiEvent, ToolAction action) {
        if (action == null) {
            return;
        }
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("type", "action");
        ev.put("name", action.name());
        ev.put("label", action.label());
        ev.put("summary", action.summary());
        ev.put("artifactIds", action.artifactIds() == null ? List.of() : action.artifactIds());
        ev.put("ok", action.ok());
        emit(onAiEvent, ev);
    }

    private void emit(Consumer<String> onAiEvent, Object payload) {
        if (onAiEvent == null) {
            return;
        }
        try {
            onAiEvent.accept(MAPPER.writeValueAsString(payload));
        } catch (Exception e) {
            log.debug("AI 事件序列化失败：{}", e.getMessage());
        }
    }

    private String briefResult(String content) {
        if (content == null) {
            return "";
        }
        String one = content.replaceAll("\\s+", " ").trim();
        return one.length() <= 90 ? one : one.substring(0, 90) + "…";
    }

    /**
     * 没被预设固定时，用户手选与规则链谁说了算。
     * ... (keep original comment)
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
        int base = ctx.getEndpoint().intVal("max_tokens", DEFAULT_MAX_TOKENS);
        String thinking = ctx.getThinkingLevel();
        if (thinking != null && "OFF".equalsIgnoreCase(thinking.trim())) {
            return base;
        }
        ResolvedEndpoint ep = ctx.getEndpoint();
        String sig = ((ep.baseUrl() == null ? "" : ep.baseUrl()) + " "
                + (ep.modelKey() == null ? "" : ep.modelKey()) + " "
                + (ep.providerCode() == null ? "" : ep.providerCode())).toLowerCase();
        boolean explicitThinking = thinking != null
                && ("HIGH".equalsIgnoreCase(thinking.trim()) || "MAX".equalsIgnoreCase(thinking.trim()));
        // DeepSeek 思考模式（自动时模型默认开启思考）会先消耗隐藏推理 token，且计入 max_tokens；
        // 预留头寸，避免可见回答只写一半就被长度截断
        if (sig.contains("deepseek") || explicitThinking) {
            return Math.min(16384, base + THINKING_HEADROOM_TOKENS);
        }
        return base;
    }
}
