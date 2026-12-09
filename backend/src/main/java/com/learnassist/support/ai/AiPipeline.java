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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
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

    private final IntentClassifier intentClassifier;
    private final Retriever retriever;
    private final RuleChainPolicy interventionPolicy;
    private final PromptAssembler promptAssembler;
    private final ChatGenerator generator;
    private final CitationExtractor citationExtractor;

    public AiPipeline(IntentClassifier intentClassifier,
                      Retriever retriever,
                      RuleChainPolicy interventionPolicy,
                      PromptAssembler promptAssembler,
                      ChatGenerator generator,
                      CitationExtractor citationExtractor) {
        this.intentClassifier = intentClassifier;
        this.retriever = retriever;
        this.interventionPolicy = interventionPolicy;
        this.promptAssembler = promptAssembler;
        this.generator = generator;
        this.citationExtractor = citationExtractor;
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

        // ⑤ 生成（流式）
        StringBuilder buf = new StringBuilder();
        int[] usage = new int[2];
        var req = new ChatGenerator.GenerateRequest(
                ctx.getEndpoint(),
                prompt.system(),
                prompt.user(),
                temperature(ctx),
                maxTokens(ctx)
        );

        generator.stream(req, delta -> {
            buf.append(delta);
            if (onDelta != null) {
                onDelta.accept(delta);
            }
        }, u -> {
            usage[0] = u.promptTokens();
            usage[1] = u.completionTokens();
        });

        String answer = buf.toString();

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
