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

        // ③ 干预判定：预设指定了强度就用预设，否则交给规则链
        if (ctx.getPresetHelpLevel() != null && !"AUTO".equals(ctx.getPresetHelpLevel())) {
            ctx.setDecision(HelpDecision.of(
                    ctx.getPresetHelpLevel(),
                    "PRESET:" + (ctx.getPresetName() == null ? "custom" : ctx.getPresetName()),
                    "已按预设「" + ctx.getPresetName() + "」调整帮助强度"));
        } else {
            ctx.setDecision(interventionPolicy.decide(ctx));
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

    private double temperature(PipelineContext ctx) {
        return ctx.getEndpoint().num("temperature", DEFAULT_TEMPERATURE);
    }

    private int maxTokens(PipelineContext ctx) {
        return ctx.getEndpoint().intVal("max_tokens", DEFAULT_MAX_TOKENS);
    }
}
