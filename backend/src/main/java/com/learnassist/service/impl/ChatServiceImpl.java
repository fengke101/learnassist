package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.HelpEventMapper;
import com.learnassist.mapper.LlmEndpointMapper;
import com.learnassist.mapper.LlmEndpointModelMapper;
import com.learnassist.mapper.LlmModelMapper;
import com.learnassist.mapper.LlmProviderMapper;
import com.learnassist.mapper.MessageCitationMapper;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.HelpEvent;
import com.learnassist.model.entity.LlmEndpoint;
import com.learnassist.model.entity.LlmEndpointModel;
import com.learnassist.model.entity.LlmModel;
import com.learnassist.model.entity.LlmPreset;
import com.learnassist.model.entity.LlmPresetItem;
import com.learnassist.model.entity.LlmProvider;
import com.learnassist.model.entity.Message;
import com.learnassist.model.entity.MessageCitation;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.model.vo.ArtifactVO;
import com.learnassist.model.vo.ChatMessageVO;
import com.learnassist.model.vo.CitationVO;
import com.learnassist.model.vo.ConversationVO;
import com.learnassist.service.ArtifactService;
import com.learnassist.service.ChatService;
import com.learnassist.support.ai.AiPipeline;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.PipelineResult;
import com.learnassist.support.ai.cite.Citation;
import com.learnassist.support.llm.EndpointResolver;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatServiceImpl extends ServiceImpl<ConversationMapper, Conversation>
        implements ChatService {

    private static final int HISTORY_WINDOW = 10;
    private static final int TITLE_MAX = 20;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MessageMapper messageMapper;
    private final MessageCitationMapper citationMapper;
    private final HelpEventMapper helpEventMapper;
    private final DocumentMapper documentMapper;
    private final LlmEndpointMapper endpointMapper;
    private final LlmEndpointModelMapper endpointModelMapper;
    private final LlmProviderMapper providerMapper;
    private final LlmModelMapper modelMapper;
    private final com.learnassist.mapper.LlmPresetMapper presetMapper;
    private final com.learnassist.mapper.LlmPresetItemMapper presetItemMapper;
    private final EndpointResolver endpointResolver;
    private final AiPipeline pipeline;
    private final ArtifactService artifactService;

    /* ==================== 会话 ==================== */

    @Override
    public List<ConversationVO> listConversations(Long userId) {
        List<Conversation> list = list(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserId, userId)
                .orderByDesc(Conversation::getUpdatedAt));

        List<Long> docIds = list.stream().map(Conversation::getSourceDocumentId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        // 用 HashMap 而不是 Map.of()：不可变 Map 的 get(null) 会抛 NPE，
        // 而大部分会话的 sourceDocumentId 就是 null
        var docTitles = new java.util.HashMap<Long, String>();
        if (!docIds.isEmpty()) {
            documentMapper.selectBatchIds(docIds)
                    .forEach(d -> docTitles.put(d.getId(), d.getTitle()));
        }

        return list.stream()
                .map(c -> toVO(c, c.getSourceDocumentId() == null
                        ? null : docTitles.get(c.getSourceDocumentId())))
                .toList();
    }

    @Override
    public ConversationVO createConversation(String title, Long userId) {
        Conversation c = new Conversation();
        c.setUserId(userId);
        c.setTitle(title == null || title.isBlank() ? "新对话" : title.trim());
        c.setMessageCount(0);
        c.setCreatedAt(OffsetDateTime.now());
        c.setUpdatedAt(OffsetDateTime.now());
        save(c);
        return toVO(c, null);
    }

    @Override
    public List<ChatMessageVO> listMessages(Long conversationId, Long userId) {
        getOwned(conversationId, userId);
        List<Message> messages = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId)
                .orderByAsc(Message::getId));

        if (messages.isEmpty()) {
            return List.of();
        }

        List<Long> ids = messages.stream().map(Message::getId).toList();
        var citations = citationMapper.selectList(Wrappers.<MessageCitation>lambdaQuery()
                .in(MessageCitation::getMessageId, ids));

        // 引用 VO 需要文档标题，批量取一次
        List<Long> chunkIds = citations.stream().map(MessageCitation::getChunkId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        var chunkDocs = new java.util.HashMap<Long, ChunkDoc>();
        if (!chunkIds.isEmpty()) {
            chunkDocs.putAll(loadChunkDocs(chunkIds));
        }

        var byMessage = citations.stream().collect(java.util.stream.Collectors.groupingBy(
                MessageCitation::getMessageId));
        var artifactsByMessage = artifactService.listByMessages(
                messages.stream().map(Message::getId).toList());

        return messages.stream().map(m -> {
            ChatMessageVO vo = toVO(m);
            vo.setArtifacts(artifactsByMessage.getOrDefault(m.getId(), List.of()));
            var list = byMessage.getOrDefault(m.getId(), List.of());
            vo.setCitations(list.stream().map(c -> {
                CitationVO cv = new CitationVO();
                cv.setChunkId(c.getChunkId());
                ChunkDoc info = chunkDocs.get(c.getChunkId());
                cv.setDocId(info == null ? null : info.docId());
                cv.setDocTitle(info == null ? "资料" : info.title());
                cv.setAnchor(c.getAnchorText());
                return cv;
            }).toList());
            return vo;
        }).toList();
    }

    /* ==================== 发消息 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO send(Long conversationId, String content, String helpLevel,
                              Long presetId, Long userId) {
        return send(conversationId, content, helpLevel, presetId, userId, null, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO send(Long conversationId, String content, String helpLevel,
                              Long presetId, Long userId, Long endpointId, String modelKey,
                              String thinkingLevel) {
        return doSend(conversationId, content, helpLevel, presetId, userId, null, null,
                null, true, null, false, endpointId, modelKey, thinkingLevel);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                                    Long presetId, Long userId, Consumer<String> onDelta) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                                    Long presetId, Long userId, Consumer<String> onDelta,
                                    Consumer<String> onTool) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                                    Long presetId, Long userId, float[] queryVector,
                                    Consumer<String> onDelta, Consumer<String> onTool) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool,
                null, true, queryVector, false, null, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                                    Long presetId, Long userId, float[] queryVector,
                                    Consumer<String> onDelta, Consumer<String> onTool,
                                    Consumer<String> onAiEvent) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool,
                onAiEvent, true, queryVector, false, null, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                                    Long presetId, Long userId, float[] queryVector,
                                    Consumer<String> onDelta, Consumer<String> onTool,
                                    Consumer<String> onAiEvent, Long endpointId, String modelKey,
                                    String thinkingLevel) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool,
                onAiEvent, true, queryVector, false, endpointId, modelKey, thinkingLevel);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void attachDocument(Long conversationId, Long documentId, Long userId) {
        getOwned(conversationId, userId);

        Document doc = documentMapper.selectById(documentId);
        if (doc == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!userId.equals(doc.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文档");
        }

        Conversation patch = new Conversation();
        patch.setId(conversationId);
        patch.setSourceDocumentId(documentId);
        patch.setUpdatedAt(OffsetDateTime.now());
        baseMapper.updateById(patch);
        log.info("会话 {} 关联文档 {}（{}）", conversationId, documentId, doc.getTitle());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMessageVO hint(Long conversationId, Long userId) {
        // 提示是针对「上一个问题」的，没有提问就无从提示
        List<Message> asks = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId)
                .eq(Message::getRole, "USER")
                .orderByDesc(Message::getId)
                .last("limit 1"));
        if (asks.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "这个会话里还没有提问，先问点什么再要提示");
        }

        String question = asks.get(0).getContent();
        String wrapped = "针对我上一个问题，只给一个思路方向或关键检查点，不要给出完整答案。\n"
                + "我上一个问题是：" + question;

        // 不落用户消息，强度固定 L2——讨提示的语义就是"别再给答案了"；
        // 跳过预生成：包装过的指令不该被提示词优化再改写一次
        return doSend(conversationId, wrapped, "L2", null, userId, null, null, null, false, null, true,
                null, null, null);
    }

    private ChatMessageVO doSend(Long conversationId, String content, String helpLevel,
                                 Long presetId, Long userId, Consumer<String> onDelta,
                                 Consumer<String> onTool) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool,
                null, true, null, false, null, null, null);
    }

    /**
     * @param persistUserMessage 是否把 content 落成一条 USER 消息。
     *                           「讨提示」场景传 false——那条包装过的请求不该出现在对话记录里。
     * @param skipPreflight      true = 跳过预生成（提示词优化 + 回答计划）
     */
    private ChatMessageVO doSend(Long conversationId, String content, String helpLevel,
                                 Long presetId, Long userId, Consumer<String> onDelta,
                                 Consumer<String> onTool, boolean persistUserMessage) {
        return doSend(conversationId, content, helpLevel, presetId, userId, onDelta, onTool,
                null, persistUserMessage, null, false, null, null, null);
    }

    private ChatMessageVO doSend(Long conversationId, String content, String helpLevel,
                                 Long presetId, Long userId, Consumer<String> onDelta,
                                 Consumer<String> onTool, Consumer<String> onAiEvent,
                                 boolean persistUserMessage, float[] queryVector,
                                 boolean skipPreflight, Long endpointId, String modelKey,
                                 String thinkingLevel) {
        Conversation conv = getOwned(conversationId, userId);

        // ① 先落用户消息，即使后续调用失败，提问也不会丢
        Long currentMsgId = null;
        if (persistUserMessage) {
            Message userMsg = new Message();
            userMsg.setConversationId(conversationId);
            userMsg.setRole("USER");
            userMsg.setContent(content);
            userMsg.setCreatedAt(OffsetDateTime.now());
            messageMapper.insert(userMsg);
            currentMsgId = userMsg.getId();
        }

        // ② 组装上下文。必须排除刚存进去的这条，否则 FIRST_ASK 规则永远不命中。
        //    不落消息时传 null，历史就是全量（提示需要看到上一个问题）。
        PipelineContext ctx = buildContext(conv, content, userId, currentMsgId, endpointId, modelKey);
        ctx.setConversationId(conversationId);
        // 用户手选的强度先落进上下文，再由 AiPipeline 决定它和规则链谁优先
        ctx.setUserHelpLevel(helpLevel);
        ctx.setQueryVector(queryVector);
        ctx.setSkipPreflight(skipPreflight);
        ctx.setThinkingLevel(normalizeThinking(thinkingLevel));
        applyPreset(ctx, presetId, userId);

        // ③ 跑管线（预生成：提示词优化 → 检索 → 回答计划 → 生成）
        PipelineResult result;
        try {
            result = pipeline.run(ctx, onDelta, onTool, onAiEvent);
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("管线执行失败 conversation#{}", conversationId, e);
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT, "回答生成失败：" + e.getMessage());
        }

        // ④ 落助手消息
        Message aiMsg = new Message();
        aiMsg.setConversationId(conversationId);
        aiMsg.setRole("ASSISTANT");
        aiMsg.setContent(result.answer());
        aiMsg.setHelpLevel(result.decision().getLevel());
        aiMsg.setHelpReason(result.decision().getReason());
        aiMsg.setEndpointId(ctx.getEndpoint().id());
        aiMsg.setModelKey(ctx.getEndpoint().modelKey());
        aiMsg.setTokenIn(result.promptTokens());
        aiMsg.setTokenOut(result.completionTokens());
        aiMsg.setLatencyMs(result.latencyMs());
        aiMsg.setTraceId(UUID.randomUUID().toString());
        aiMsg.setCreatedAt(OffsetDateTime.now());
        aiMsg.setOptimizedPrompt(result.optimizedPrompt());
        if (result.plan() != null) {
            aiMsg.setPlanJson(MAPPER.convertValue(result.plan(),
                    new TypeReference<Map<String, Object>>() { }));
        }
        if (result.toolTrace() != null && !result.toolTrace().isEmpty()) {
            aiMsg.setToolTrace(MAPPER.convertValue(result.toolTrace(),
                    new TypeReference<List<Map<String, Object>>>() { }));
        }
        messageMapper.insert(aiMsg);

        // 本轮工具生成的产物挂到这条消息上（工具先落库时还不知道 message_id）
        if (result.artifactIds() != null && !result.artifactIds().isEmpty()) {
            artifactService.attachToMessage(result.artifactIds(), aiMsg.getId());
        }

        // ⑤ 引用
        int seq = 0;
        for (Citation c : result.citations()) {
            MessageCitation mc = new MessageCitation();
            mc.setMessageId(aiMsg.getId());
            mc.setChunkId(c.getChunkId());
            mc.setSeq(seq++);
            mc.setAnchorText(c.getAnchorText());
            citationMapper.insert(mc);
        }

        // ⑥ 干预事件——这是产品的核心数据资产
        HelpEvent event = new HelpEvent();
        event.setUserId(userId);
        event.setMessageId(aiMsg.getId());
        event.setLevel(result.decision().getLevel());
        event.setRuleHit(result.decision().getRuleHit());
        event.setReason(result.decision().getReason());
        event.setModelScore(result.decision().getModelScore() == null
                ? null : BigDecimal.valueOf(result.decision().getModelScore()));
        event.setCreatedAt(OffsetDateTime.now());
        helpEventMapper.insert(event);

        // ⑦ 会话计数与标题
        Conversation patch = new Conversation();
        patch.setId(conversationId);
        patch.setUpdatedAt(OffsetDateTime.now());
        patch.setMessageCount(conv.getMessageCount() == null ? 2 : conv.getMessageCount() + 2);
        if ("新对话".equals(conv.getTitle())) {
            patch.setTitle(content.length() > TITLE_MAX ? content.substring(0, TITLE_MAX) : content);
        }
        updateById(patch);

        ChatMessageVO vo = toVO(aiMsg);
        vo.setArtifacts(artifactService.listByMessage(aiMsg.getId()));
        vo.setCitations(result.citations().stream().map(c -> {
            CitationVO cv = new CitationVO();
            cv.setChunkId(c.getChunkId());
            cv.setDocId(c.getDocumentId());
            cv.setDocTitle(c.getDocTitle());
            cv.setAnchor(c.getAnchorText());
            return cv;
        }).toList());
        return vo;
    }

    /* ==================== 内部 ==================== */

    /**
     * 套用预设：帮助强度由预设决定，请求参数覆盖端点级配置。
     *
     * <p>系统提示词不参与——它固定在 PromptAssembler 里，是产品语义的一部分。
     */
    private void applyPreset(PipelineContext ctx, Long presetId, Long userId) {
        if (presetId == null) {
            return;
        }
        LlmPreset preset = presetMapper.selectById(presetId);
        if (preset == null) {
            return;
        }
        boolean system = Boolean.TRUE.equals(preset.getIsSystem());
        if (!system && !java.util.Objects.equals(preset.getUserId(), userId)) {
            log.warn("用户 {} 试图使用不属于自己的预设 {}", userId, presetId);
            return;
        }

        ctx.setPresetHelpLevel(preset.getDefaultHelpLevel());
        ctx.setPresetName(preset.getName());
        ctx.setPresetPrompt(preset.getPrompt());

        var items = presetItemMapper.selectList(Wrappers.<LlmPresetItem>lambdaQuery()
                .eq(LlmPresetItem::getPresetId, presetId));
        if (items.isEmpty()) {
            return;
        }

        Map<String, Object> all = items.stream().collect(
                java.util.stream.Collectors.toMap(
                        LlmPresetItem::getParamCode,
                        i -> coerce(i.getValueText()), (a, b) -> a));

        // rules.* 是给干预规则看的，不能混进模型请求参数——
        // 未知参数有的厂商直接 400，有的静默忽略，都是坑
        Map<String, Object> presetParams = new java.util.LinkedHashMap<>();
        Map<String, Object> ruleParams = new java.util.LinkedHashMap<>();
        all.forEach((k, v) -> {
            if (k.startsWith("rules.")) {
                ruleParams.put(k.substring("rules.".length()), v);
            } else {
                presetParams.put(k, v);
            }
        });
        ctx.setRuleParams(ruleParams);

        ResolvedEndpoint base = ctx.getEndpoint();
        Map<String, Object> merged = com.learnassist.support.llm.ParamMerger
                .merge(base.params(), presetParams);

        // ResolvedEndpoint 是不可变 record，参数变了要重建
        ctx.setEndpoint(new ResolvedEndpoint(
                base.id(), base.providerCode(), base.protocol(), base.baseUrl(),
                base.apiKey(), base.modelKey(), base.scope(), base.timeoutMs(),
                base.modelsPath(), merged));
    }

    private Object coerce(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim();
        if ("true".equalsIgnoreCase(v)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(v)) {
            return Boolean.FALSE;
        }
        try {
            // 不能写三元返回：double 与 long 会做数值提升，整数也会变成 Double（1400.0）
            // 导致发给模型接口的 max_tokens 变成浮点被 422 拒绝
            if (v.contains(".")) {
                return Double.parseDouble(v);
            }
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return v;
        }
    }

    private PipelineContext buildContext(Conversation conv, String content,
                                         Long userId, Long currentMessageId, Long endpointId,
                                         String modelKey) {
        PipelineContext ctx = new PipelineContext();
        ctx.setUserId(userId);
        ctx.setQuestion(content);

        // 历史：最近 N 条，正序。lt 条件排除当前这条提问
        List<Message> recent = messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conv.getId())
                .lt(currentMessageId != null, Message::getId, currentMessageId)
                .orderByDesc(Message::getId)
                .last("limit " + HISTORY_WINDOW));
        ctx.setHistory(recent.stream()
                .sorted(java.util.Comparator.comparing(Message::getId))
                .map(m -> new PipelineContext.HistoryTurn(m.getRole(), m.getContent()))
                .toList());

        ctx.setEndpoint(resolveChatEndpoint(userId, endpointId, modelKey));
        return ctx;
    }

    /** 思考强度归一化：不认识的值一律 AUTO（不传参数，交给模型默认） */
    private static String normalizeThinking(String raw) {
        if (raw == null) {
            return "AUTO";
        }
        return switch (raw.trim().toUpperCase()) {
            case "OFF", "HIGH", "MAX" -> raw.trim().toUpperCase();
            default -> "AUTO";
        };
    }

    /**
     * 解析这次对话使用的 CHAT 端点：
     * 对话页选了「链接」(endpointId) 就用那条链接及其默认模型；没选就用用户默认/最早的链接。
     */
    private ResolvedEndpoint resolveChatEndpoint(Long userId, Long endpointId, String modelKey) {
        if (endpointId != null) {
            LlmEndpoint ep = endpointMapper.selectById(endpointId);
            if (ep == null || !userId.equals(ep.getUserId())
                    || !"CHAT".equals(ep.getScope()) || !"ACTIVE".equals(ep.getStatus())) {
                throw new BizException(ErrorCode.NOT_FOUND, "所选链接不存在或不可用，请到设置页检查");
            }
            ResolvedEndpoint one = resolveEndpointOf(ep, modelKey);
            if (one != null) {
                return one;
            }
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "所选链接缺少可用模型，请到设置页检查");
        }

        List<LlmEndpoint> endpoints = endpointMapper.selectList(Wrappers.<LlmEndpoint>lambdaQuery()
                .eq(LlmEndpoint::getUserId, userId)
                .eq(LlmEndpoint::getScope, "CHAT")
                .eq(LlmEndpoint::getStatus, "ACTIVE")
                .orderByDesc(LlmEndpoint::getIsDefault)
                .orderByAsc(LlmEndpoint::getId));

        if (endpoints.isEmpty()) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                    "还没有可用的对话模型，请先到设置页添加一套配置");
        }

        for (LlmEndpoint ep : endpoints) {
            ResolvedEndpoint one = resolveEndpointOf(ep, null);
            if (one != null) {
                return one;
            }
        }
        throw new BizException(ErrorCode.LLM_NOT_CONFIGURED,
                "配置存在但缺少可用模型，请到设置页检查");
    }

    /**
     * 一条链接解析成可调用端点：
     * 指定了 modelKey（对话页模型选择器选了链接里的某个模型）就必须命中该链接下这个模型；
     * 没指定则取默认模型（其次最早）。解析失败返回 null。
     */
    private ResolvedEndpoint resolveEndpointOf(LlmEndpoint ep, String modelKey) {
        LlmEndpointModel binding;
        if (modelKey != null && !modelKey.isBlank()) {
            binding = endpointModelMapper.selectOne(
                    Wrappers.<LlmEndpointModel>lambdaQuery()
                            .eq(LlmEndpointModel::getEndpointId, ep.getId())
                            .eq(LlmEndpointModel::getModelKey, modelKey.trim())
                            .last("limit 1"));
            if (binding == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "所选模型不在这个链接里，请重新选择");
            }
        } else {
            binding = endpointModelMapper.selectOne(
                    Wrappers.<LlmEndpointModel>lambdaQuery()
                            .eq(LlmEndpointModel::getEndpointId, ep.getId())
                            .orderByDesc(LlmEndpointModel::getIsDefault)
                            .orderByAsc(LlmEndpointModel::getId)
                            .last("limit 1"));
        }
        if (binding == null || binding.getModelKey() == null || binding.getModelKey().isBlank()) {
            return null;
        }
        LlmProvider provider = providerMapper.selectById(ep.getProviderId());
        LlmModel model = binding.getModelId() == null
                ? null : modelMapper.selectById(binding.getModelId());
        try {
            return endpointResolver.resolve(ep, binding, provider, model, List.of());
        } catch (RuntimeException e) {
            log.warn("端点 #{} 解析失败：{}", ep.getId(), e.getMessage());
            return null;
        }
    }

    private Conversation getOwned(Long id, Long userId) {
        Conversation c = getById(id);
        if (c == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在");
        }
        if (!userId.equals(c.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该会话");
        }
        return c;
    }

    /** chunk 所属文档的信息，引用芯片跳转需要 docId */
    private record ChunkDoc(Long docId, String title) {
    }

    private java.util.Map<Long, ChunkDoc> loadChunkDocs(List<Long> chunkIds) {
        var rows = citationMapper.selectChunkTitles(chunkIds);
        return rows.stream().collect(java.util.stream.Collectors.toMap(
                r -> ((Number) r.get("chunkId")).longValue(),
                r -> new ChunkDoc(
                        r.get("docId") == null ? null : ((Number) r.get("docId")).longValue(),
                        String.valueOf(r.get("docTitle"))),
                (a, b) -> a));
    }

    private ConversationVO toVO(Conversation c, String sourceDoc) {
        ConversationVO vo = new ConversationVO();
        vo.setId(c.getId());
        vo.setTitle(c.getTitle());
        vo.setSourceDoc(sourceDoc);
        vo.setUpdatedAt(relativeTime(c.getUpdatedAt()));
        vo.setGroup(group(c.getUpdatedAt()));
        return vo;
    }

    private ChatMessageVO toVO(Message m) {
        ChatMessageVO vo = new ChatMessageVO();
        vo.setId(m.getId());
        vo.setRole(m.getRole());
        vo.setContent(m.getContent());
        vo.setHelpLevel(m.getHelpLevel());
        vo.setHelpReason(m.getHelpReason());
        vo.setTokenIn(m.getTokenIn());
        vo.setTokenOut(m.getTokenOut());
        vo.setCostEstimate(m.getCostEstimate());
        vo.setCreatedAt(m.getCreatedAt());
        vo.setCitations(List.of());
        vo.setOptimizedPrompt(m.getOptimizedPrompt());
        Map<String, Object> plan = m.getPlanJson();
        vo.setPlan(plan == null || plan.isEmpty() ? null : plan);
        vo.setToolTrace(m.getToolTrace() == null ? List.of() : m.getToolTrace());
        vo.setArtifacts(List.of());
        return vo;
    }

    private String group(OffsetDateTime t) {
        if (t == null) {
            return "earlier";
        }
        LocalDate d = t.atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = LocalDate.now();
        if (d.equals(today)) {
            return "today";
        }
        if (d.equals(today.minusDays(1))) {
            return "yesterday";
        }
        return "earlier";
    }

    private String relativeTime(OffsetDateTime t) {
        if (t == null) {
            return "";
        }
        var z = t.atZoneSameInstant(ZoneId.systemDefault());
        LocalDate d = z.toLocalDate();
        LocalDate today = LocalDate.now();
        if (d.equals(today)) {
            return "%02d:%02d".formatted(z.getHour(), z.getMinute());
        }
        if (d.equals(today.minusDays(1))) {
            return "昨天";
        }
        return "%d-%02d-%02d".formatted(d.getYear(), d.getMonthValue(), d.getDayOfMonth());
    }
}
