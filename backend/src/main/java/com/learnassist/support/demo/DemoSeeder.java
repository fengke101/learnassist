package com.learnassist.support.demo;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.AppUserMapper;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.HelpEventMapper;
import com.learnassist.mapper.MessageCitationMapper;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.mapper.ReviewAnswerMapper;
import com.learnassist.mapper.ReviewItemMapper;
import com.learnassist.mapper.ReviewOptionMapper;
import com.learnassist.mapper.ReviewQuestionMapper;
import com.learnassist.mapper.ReviewSessionMapper;
import com.learnassist.mapper.TodoItemMapper;
import com.learnassist.model.entity.AppUser;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.model.entity.HelpEvent;
import com.learnassist.model.entity.Message;
import com.learnassist.model.entity.MessageCitation;
import com.learnassist.model.entity.ReviewAnswer;
import com.learnassist.model.entity.ReviewItem;
import com.learnassist.model.entity.ReviewOption;
import com.learnassist.model.entity.ReviewQuestion;
import com.learnassist.model.entity.ReviewSession;
import com.learnassist.model.entity.TodoItem;
import com.learnassist.support.ai.retrieve.ChunkVectorIndexer;
import com.learnassist.support.doc.AudioTranscriptParser;
import com.learnassist.support.doc.ChunkSplitter;
import com.learnassist.support.doc.ConceptExtractor;
import com.learnassist.support.doc.DocumentParser;
import com.learnassist.support.doc.LocalFileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 演示种子：给演示账号（root / 123456）灌一套能直接演示的数据。
 *
 * <p>只在 {@code learnassist.demo-seed.enabled=true} 时由 {@link DemoSeedRunner} 调用。
 * 幂等：账号、文档、对话、复习项、历史曲线、待办各自按特征存在性判断，重复启动不会重复灌。
 *
 * <p>文档不是往库里塞假块，而是走真实解析链路（DocumentParser → ChunkSplitter → 概念抽取 → 向量索引）：
 * 阅读器、检索、证据锚点、复习出题拿到的都是同一条链路产出的数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoSeeder {

    public static final String DEMO_USERNAME = "root";
    public static final String DEMO_PASSWORD = "123456";

    static final String DOC_OS_TITLE = "操作系统 · 进程与线程（课堂笔记）";
    static final String DOC_TCP_TITLE = "计算机网络 · TCP 与拥塞控制（复习提纲）";
    static final String DOC_MATH_TITLE = "高等数学 · 极限与连续（速记）";
    static final String DOC_LECTURE_TITLE = "课堂录音 · 进程与线程（演示讲解）";

    private final AppUserMapper userMapper;
    private final DocumentMapper documentMapper;
    private final DocumentChunkMapper chunkMapper;
    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final MessageCitationMapper citationMapper;
    private final HelpEventMapper helpEventMapper;
    private final ReviewItemMapper reviewItemMapper;
    private final ReviewQuestionMapper reviewQuestionMapper;
    private final ReviewOptionMapper reviewOptionMapper;
    private final ReviewSessionMapper reviewSessionMapper;
    private final ReviewAnswerMapper reviewAnswerMapper;
    private final TodoItemMapper todoMapper;

    private final LocalFileStorage storage;
    private final List<DocumentParser> parsers;
    private final ChunkSplitter splitter;
    private final ConceptExtractor conceptExtractor;
    private final ChunkVectorIndexer vectorIndexer;
    private final AudioTranscriptParser transcriptParser;

    /** 灌入演示数据。整体在一个事务里：中途失败全部回滚，不会留下半套数据。 */
    @Transactional(rollbackFor = Exception.class)
    public void seed() {
        AppUser user = ensureUser();
        Long uid = user.getId();

        Map<String, Document> docs = ensureDocuments(uid);
        Document os = docs.get("PDF");
        Document tcp = docs.get("DOCX");
        Document lecture = docs.get("AUDIO");
        List<DocumentChunk> osChunks = chunksOf(os.getId());
        List<DocumentChunk> tcpChunks = chunksOf(tcp.getId());
        List<DocumentChunk> lectureChunks = chunksOf(lecture.getId());

        seedConversations(uid, os, osChunks, tcp, tcpChunks, lecture, lectureChunks);
        seedReviewItems(uid, os, osChunks, tcp, tcpChunks);
        seedHelpHistory(uid);
        seedTodos(uid);

        log.info("演示种子就绪：账号 {} / {}（id={}，文档 {} 份）",
                DEMO_USERNAME, DEMO_PASSWORD, uid, docs.size());
    }

    /* ==================== 账号 ==================== */

    private AppUser ensureUser() {
        AppUser exist = userMapper.selectOne(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getUsername, DEMO_USERNAME)
                .last("limit 1"));
        if (exist != null) {
            // 已存在则不改密码：演示期间可能被手动改过，种子不能覆盖
            return exist;
        }
        AppUser user = new AppUser();
        user.setUsername(DEMO_USERNAME);
        user.setPasswordHash(BCrypt.hashpw(DEMO_PASSWORD));
        user.setInitials("RT");
        user.setStatus("ACTIVE");
        user.setCreatedAt(OffsetDateTime.now());
        user.setUpdatedAt(OffsetDateTime.now());
        userMapper.insert(user);
        log.info("已创建演示账号 {}（id={}）", DEMO_USERNAME, user.getId());
        return user;
    }

    /* ==================== 文档 ==================== */

    private Map<String, Document> ensureDocuments(Long uid) {
        List<Document> existing = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, uid)
                .in(Document::getTitle, List.of(DOC_OS_TITLE, DOC_TCP_TITLE, DOC_MATH_TITLE, DOC_LECTURE_TITLE)));
        Map<String, Document> byType = new HashMap<>();
        for (Document d : existing) {
            byType.put(d.getDocType(), d);
        }

        if (!byType.containsKey("PDF")) {
            byType.put("PDF", parseAndStore(uid, "demo/demo-os.pdf", "demo-os.pdf",
                    DOC_OS_TITLE, "PDF", "pdf"));
        }
        if (!byType.containsKey("DOCX")) {
            byType.put("DOCX", parseAndStore(uid, "demo/demo-tcp.docx", "demo-tcp.docx",
                    DOC_TCP_TITLE, "DOCX", "docx"));
        }
        if (!byType.containsKey("MARKDOWN")) {
            byType.put("MARKDOWN", parseAndStore(uid, "demo/demo-math.md", "demo-math.md",
                    DOC_MATH_TITLE, "MARKDOWN", "md"));
        }
        if (!byType.containsKey("AUDIO")) {
            byType.put("AUDIO", storeAudioLecture(uid));
        }
        return byType;
    }

    /**
     * 落盘 → 解析 → 切块 → 概念 → 状态 READY → 向量索引。
     * 与 ParseWorker 的解析步骤一致，只是同步执行，种子灌完就能用。
     */
    private Document parseAndStore(Long uid, String resource, String filename,
                                   String title, String docType, String ext) {
        try {
            byte[] bytes;
            try (InputStream in = new ClassPathResource(resource).getInputStream()) {
                bytes = in.readAllBytes();
            }

            String key = uid + "/" + UUID.randomUUID() + "." + ext;
            Path target = storage.resolve(key);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);

            OffsetDateTime now = OffsetDateTime.now();
            Document doc = new Document();
            doc.setUserId(uid);
            doc.setTitle(title);
            doc.setDocType(docType);
            doc.setStatus("PARSING");
            doc.setProgress(50);
            doc.setSizeBytes((long) bytes.length);
            doc.setStorageKey(key);
            doc.setChunkCount(0);
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            documentMapper.insert(doc);

            DocumentParser parser = parsers.stream()
                    .filter(p -> p.supports().contains(ext))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("没有可用的解析器处理 ." + ext));
            DocumentParser.ParsedDocument parsed = parser.parse(target, uid);
            List<ChunkSplitter.ChunkDraft> drafts = splitter.split(parsed);
            if (drafts.isEmpty()) {
                throw new IllegalStateException("演示文档没有解析出文本：" + filename);
            }

            for (ChunkSplitter.ChunkDraft d : drafts) {
                DocumentChunk chunk = new DocumentChunk();
                chunk.setDocumentId(doc.getId());
                chunk.setSeq(d.seq());
                chunk.setContent(d.content());
                chunk.setPageNo(d.pageNo());
                chunk.setTokenCount(d.tokenCount());
                chunk.setConcepts(conceptExtractor.extract(d.content()));
                chunk.setReviewState("APPROVED");
                chunk.setCreatedAt(now);
                chunkMapper.insert(chunk);
            }

            Document patch = new Document();
            patch.setId(doc.getId());
            patch.setStatus("READY");
            patch.setProgress(100);
            patch.setPageCount(parsed.pages().size());
            patch.setChunkCount(drafts.size());
            patch.setUpdatedAt(OffsetDateTime.now());
            documentMapper.updateById(patch);

            vectorIndexer.indexDocument(doc.getId());

            doc.setStatus("READY");
            doc.setProgress(100);
            doc.setPageCount(parsed.pages().size());
            doc.setChunkCount(drafts.size());
            log.info("演示文档已解析：{}（{} 块 / {} 页）", title, drafts.size(), parsed.pages().size());
            return doc;
        } catch (Exception e) {
            throw new IllegalStateException("演示文档灌入失败：" + filename + " — " + e.getMessage(), e);
        }
    }

    private List<DocumentChunk> chunksOf(Long docId) {
        return chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                .eq(DocumentChunk::getDocumentId, docId)
                .orderByAsc(DocumentChunk::getSeq));
    }

    private DocumentChunk chunkWith(List<DocumentChunk> chunks, String keyword) {
        return chunks.stream()
                .filter(c -> c.getContent() != null && c.getContent().contains(keyword))
                .findFirst()
                .orElseGet(() -> chunks.get(0));
    }

    /* ==================== 对话 ==================== */

    private void seedConversations(Long uid, Document os, List<DocumentChunk> osChunks,
                                   Document tcp, List<DocumentChunk> tcpChunks,
                                   Document lecture, List<DocumentChunk> lectureChunks) {
        OffsetDateTime now = OffsetDateTime.now();
        seedConvProcessSwitch(uid, os, osChunks, now);
        seedConvTcp(uid, tcp, tcpChunks, now);
        seedConvTimeSlice(uid, os, osChunks, now);
        seedConvLecture(uid, lecture, lectureChunks, now);
    }

    /** 按标题判重：一条会话已存在就跳过它（其余新增的会话照样补上） */
    private boolean convExists(Long uid, String title) {
        return conversationMapper.selectCount(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserId, uid)
                .eq(Conversation::getTitle, title)) > 0;
    }

    /** 会话一：提示 → 追问 → 直答（L2 → L1），4 天前 */
    private void seedConvProcessSwitch(Long uid, Document os, List<DocumentChunk> osChunks,
                                       OffsetDateTime now) {
        String title = "演示 · 为什么进程切换比线程切换开销大？";
        if (convExists(uid, title)) {
            return;
        }
        OffsetDateTime d1 = now.minusDays(4);
        Conversation c1 = conversation(uid, title, os.getId(), 4, d1);
        msg(c1.getId(), "USER", "为什么进程切换比线程切换开销大？", null, null, d1, null, null);
        Message a1 = msg(c1.getId(), "ASSISTANT",
                "先别急着看结论：进程切换时，内核要换掉哪一样东西？换掉之后，CPU 里哪些缓存会跟着失效？\n\n"
                        + "带着这两个问题翻一下笔记第 2 页「进程切换为什么更贵」，再试着用自己的话讲一遍。",
                "L2", "首次提问，先给提示，剩下的自己想一想", d1.plusSeconds(14), 820, 96);
        cite(a1.getId(), chunkWith(osChunks, "页表基址寄存器"), 0);

        OffsetDateTime u2At = d1.plusMinutes(2);
        msg(c1.getId(), "USER", "那它具体保存和恢复了哪些内容？", null, null, u2At, null, null);
        Message a2 = msg(c1.getId(), "ASSISTANT",
                "进程切换要保存与恢复程序计数器、通用寄存器、栈指针和状态字，同时必须更换页表基址寄存器指向的地址空间。"
                        + "地址空间一换，TLB 里的地址翻译结果随之失效，后续访问还会触发缺页与缓存未命中——"
                        + "这部分隐式开销往往比保存寄存器本身还大。\n\n"
                        + "线程切换发生在同一进程内部，地址空间与页表保持不变、TLB 无需刷新，"
                        + "只需保存与恢复线程私有的寄存器集合、栈指针和程序计数器。\n\n"
                        + "所以结论是：进程切换贵在「换地址空间」，线程切换只贵在「换执行现场」。",
                "L1", "用户明确追问，直接给完整答案", u2At.plusSeconds(16), 1240, 208);
        cite(a2.getId(), chunkWith(osChunks, "页表基址寄存器"), 0);
        cite(a2.getId(), chunkWith(osChunks, "线程是进程内部的一条执行路径"), 1);

        helpEvent(uid, a1.getId(), "L2", "FIRST_ASK", "首次提问，先给提示，剩下的自己想一想",
                true, null, d1.plusSeconds(14));
        helpEvent(uid, a2.getId(), "L1", "ASKED_FOR_ANSWER", "用户明确追问，直接给完整答案",
                true, true, u2At.plusSeconds(16));
    }

    /** 会话二：反问引导（L3）→ 追问 → 提示（L2），2 天前 */
    private void seedConvTcp(Long uid, Document tcp, List<DocumentChunk> tcpChunks, OffsetDateTime now) {
        String title = "演示 · TCP 为什么是三次握手而不是两次？";
        if (convExists(uid, title)) {
            return;
        }
        OffsetDateTime d2 = now.minusDays(2);
        Conversation c2 = conversation(uid, title, tcp.getId(), 4, d2);
        msg(c2.getId(), "USER", "TCP 为什么是三次握手而不是两次？", null, null, d2, null, null);
        Message a3 = msg(c2.getId(), "ASSISTANT",
                "如果只有两次握手，服务端在回复确认之后就认为连接建立了。请你想一想："
                        + "这时候服务端能确认客户端已经收到了它的初始序号吗？\n\n"
                        + "再想一层：网络中滞留的、早已失效的历史连接请求到达服务端时，两次握手会带来什么后果？",
                "L3", "概念理解类问题，先反问引导", d2.plusSeconds(12), 760, 88);
        cite(a3.getId(), chunkWith(tcpChunks, "为什么需要三次"), 0);

        OffsetDateTime u4At = d2.plusMinutes(3);
        msg(c2.getId(), "USER", "那第二次握手里的 y 起什么作用？", null, null, u4At, null, null);
        Message a4 = msg(c2.getId(), "ASSISTANT",
                "y 是服务端的初始序号。第二次握手同时做了两件事：确认客户端的 x（ack=x+1），"
                        + "并把服务端的初始序号 y 告诉客户端。\n\n"
                        + "客户端的第三次 ACK（ack=y+1）才让服务端确认：客户端确实收到了 y。"
                        + "两边各自的发送能力与对方的接收能力都得到确认，初始序号也完成同步，连接才算真正建立。",
                "L2", "追问具体字段，给出关键提示", u4At.plusSeconds(15), 1120, 176);
        cite(a4.getId(), chunkWith(tcpChunks, "为什么需要三次"), 0);

        helpEvent(uid, a3.getId(), "L3", "GUIDE", "概念理解类问题，先反问引导",
                true, null, d2.plusSeconds(12));
        helpEvent(uid, a4.getId(), "L2", "REPEAT_ASK", "追问具体字段，给出关键提示",
                false, false, u4At.plusSeconds(15));
    }

    /** 会话三：今天的直接提问（L1），引用听课笔记 */
    private void seedConvTimeSlice(Long uid, Document os, List<DocumentChunk> osChunks, OffsetDateTime now) {
        String title = "演示 · 时间片轮转的时间片取多大合适？";
        if (convExists(uid, title)) {
            return;
        }
        OffsetDateTime d3 = now.minusHours(3);
        Conversation c3 = conversation(uid, title, os.getId(), 2, d3);
        msg(c3.getId(), "USER", "时间片轮转的时间片取多大合适？", null, null, d3, null, null);
        Message a5 = msg(c3.getId(), "ASSISTANT",
                "一般取 10 到 100 毫秒。时间片过大，每个进程都能在一个时间片内跑完，轮转就退化成先来先服务（FCFS）；"
                        + "时间片过小，上下文切换过于频繁，切换开销占比上升、吞吐量下降。\n\n"
                        + "实际系统里常配合多级反馈队列：新进程进最高优先级队列拿小时间片，"
                        + "一个时间片没跑完就降到下一级队列并放宽时间片。",
                "L1", "直接提问知识点，给出完整解答", d3.plusSeconds(15), 980, 168);
        cite(a5.getId(), chunkWith(osChunks, "退化为先来先服务"), 0);
        helpEvent(uid, a5.getId(), "L1", "FALLBACK", "直接提问知识点，给出完整解答",
                null, null, d3.plusSeconds(15));
    }

    /** 会话四：课堂录音（音频时间锚点），1 小时前 */
    private void seedConvLecture(Long uid, Document lecture, List<DocumentChunk> lectureChunks,
                                 OffsetDateTime now) {
        String title = "演示 · 课堂录音里怎么解释进程切换的代价？";
        if (convExists(uid, title)) {
            return;
        }
        OffsetDateTime d4 = now.minusHours(1);
        Conversation c4 = conversation(uid, title, lecture.getId(), 2, d4);
        msg(c4.getId(), "USER", "课堂录音里是怎么解释进程切换代价的？", null, null, d4, null, null);
        Message a6 = msg(c4.getId(), "ASSISTANT",
                "录音里是这么说的：进程切换必须更换地址空间，页表一换，TLB 随之失效，"
                        + "这就是进程切换开销更大的原因。\n\n"
                        + "同一进程中的线程共享地址空间，线程切换不需要更换页表，也不会刷新 TLB。",
                "L1", "对课堂录音的追问，直接给出要点", d4.plusSeconds(12), 860, 132);
        cite(a6.getId(), chunkWith(lectureChunks, "TLB 随之失效"), 0);
        helpEvent(uid, a6.getId(), "L1", "FALLBACK", "对课堂录音的追问，直接给出要点",
                true, null, d4.plusSeconds(12));
    }

    /** 与 RetrievalHit.anchor() 同口径：音频块给 m:ss，其余给 p.N */
    private String anchorOf(DocumentChunk chunk) {
        if (chunk.getAudioStartMs() != null) {
            int totalSec = Math.max(0, chunk.getAudioStartMs() / 1000);
            return "%d:%02d".formatted(totalSec / 60, totalSec % 60);
        }
        return chunk.getPageNo() != null ? "p." + chunk.getPageNo() : "";
    }

    /**
     * 课堂录音演示文档：TTS 合成的 wav + 由已知讲稿生成的分段毫秒时间戳
     * （等价于浏览器本地 Whisper 的输出；走 AudioTranscriptParser 这条真实解析路径）。
     */
    private Document storeAudioLecture(Long uid) {
        try {
            byte[] bytes = readResource("demo/demo-lecture.wav");
            String transcriptJson = new String(readResource("demo/demo-lecture.transcript.json"),
                    StandardCharsets.UTF_8);

            String key = uid + "/" + UUID.randomUUID() + ".wav";
            Path target = storage.resolve(key);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);

            OffsetDateTime now = OffsetDateTime.now();
            Document doc = new Document();
            doc.setUserId(uid);
            doc.setTitle(DOC_LECTURE_TITLE);
            doc.setDocType("AUDIO");
            doc.setStatus("PARSING");
            doc.setProgress(50);
            doc.setSizeBytes((long) bytes.length);
            doc.setStorageKey(key);
            doc.setPreTranscript(transcriptJson);
            doc.setChunkCount(0);
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            documentMapper.insert(doc);

            AudioTranscriptParser.Transcript transcript = transcriptParser.parse(transcriptJson);
            DocumentParser.ParsedDocument parsed = transcript.document();
            List<ChunkSplitter.ChunkDraft> drafts = splitter.split(parsed);
            for (ChunkSplitter.ChunkDraft d : drafts) {
                DocumentChunk chunk = new DocumentChunk();
                chunk.setDocumentId(doc.getId());
                chunk.setSeq(d.seq());
                chunk.setContent(d.content());
                chunk.setPageNo(d.pageNo());
                chunk.setAudioStartMs(d.startMs());
                chunk.setAudioEndMs(d.endMs());
                chunk.setTokenCount(d.tokenCount());
                chunk.setConcepts(conceptExtractor.extract(d.content()));
                chunk.setReviewState("APPROVED");
                chunk.setCreatedAt(now);
                chunkMapper.insert(chunk);
            }

            Integer durationSec = transcript.durationMs() != null && transcript.durationMs() > 0
                    ? (int) Math.ceil(transcript.durationMs() / 1000.0) : null;

            Document patch = new Document();
            patch.setId(doc.getId());
            patch.setStatus("READY");
            patch.setProgress(100);
            patch.setPageCount(parsed.pages().size());
            patch.setChunkCount(drafts.size());
            patch.setDurationSec(durationSec);
            patch.setUpdatedAt(OffsetDateTime.now());
            documentMapper.updateById(patch);

            vectorIndexer.indexDocument(doc.getId());

            doc.setStatus("READY");
            doc.setProgress(100);
            doc.setPageCount(parsed.pages().size());
            doc.setChunkCount(drafts.size());
            doc.setDurationSec(durationSec);
            log.info("演示文档已解析：{}（{} 段 / {} 秒）", DOC_LECTURE_TITLE, drafts.size(), durationSec);
            return doc;
        } catch (Exception e) {
            throw new IllegalStateException("演示音频灌入失败：" + e.getMessage(), e);
        }
    }

    private byte[] readResource(String resource) throws Exception {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            return in.readAllBytes();
        }
    }

    private Conversation conversation(Long uid, String title, Long sourceDocId,
                                      int messageCount, OffsetDateTime at) {
        Conversation c = new Conversation();
        c.setUserId(uid);
        c.setTitle(title);
        c.setSourceDocumentId(sourceDocId);
        c.setMessageCount(messageCount);
        c.setCreatedAt(at);
        c.setUpdatedAt(at);
        conversationMapper.insert(c);
        return c;
    }

    private Message msg(Long convId, String role, String content, String helpLevel,
                        String helpReason, OffsetDateTime at, Integer tokenIn, Integer tokenOut) {
        Message m = new Message();
        m.setConversationId(convId);
        m.setRole(role);
        m.setContent(content);
        m.setHelpLevel(helpLevel);
        m.setHelpReason(helpReason);
        m.setTokenIn(tokenIn);
        m.setTokenOut(tokenOut);
        m.setLatencyMs(helpLevel == null ? null : 1840);
        m.setCreatedAt(at);
        messageMapper.insert(m);
        return m;
    }

    private void cite(Long messageId, DocumentChunk chunk, int seq) {
        MessageCitation mc = new MessageCitation();
        mc.setMessageId(messageId);
        mc.setChunkId(chunk.getId());
        mc.setSeq(seq);
        mc.setAnchorText(anchorOf(chunk));
        citationMapper.insert(mc);
    }

    private void helpEvent(Long uid, Long messageId, String level, String ruleHit, String reason,
                           Boolean helpful, Boolean resolved, OffsetDateTime at) {
        HelpEvent e = new HelpEvent();
        e.setUserId(uid);
        e.setMessageId(messageId);
        e.setLevel(level);
        e.setRuleHit(ruleHit);
        e.setReason(reason);
        e.setHelpful(helpful);
        e.setResolvedIndependently(resolved);
        e.setCreatedAt(at);
        helpEventMapper.insert(e);
    }

    /* ==================== 复习 ==================== */

    private void seedReviewItems(Long uid, Document os, List<DocumentChunk> osChunks,
                                 Document tcp, List<DocumentChunk> tcpChunks) {
        List<String> names = List.of(
                "进程切换与线程切换的开销差异",
                "时间片轮转中时间片长度的影响",
                "TCP 三次握手的必要性");
        if (reviewItemMapper.selectCount(Wrappers.<ReviewItem>lambdaQuery()
                .eq(ReviewItem::getUserId, uid)
                .in(ReviewItem::getName, names)) > 0) {
            log.info("演示复习项已存在，跳过");
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();

        ReviewItem i1 = reviewItem(uid, os.getId(), chunkWith(osChunks, "页表基址寄存器").getId(),
                "操作系统", names.get(0), 62, 2,
                now.minusDays(1), now.plusDays(2), now.minusDays(5));
        ReviewQuestion q1 = question(i1.getId(),
                "下列关于进程切换与线程切换开销的说法，正确的是？", "B",
                "进程切换必须更换页表基址寄存器指向的地址空间，TLB 随之失效，后续还会触发缺页与缓存未命中；"
                        + "线程切换在同一进程内，地址空间不变，只需保存与恢复线程私有现场。",
                new String[]{
                        "线程切换必须更换地址空间并刷新 TLB",
                        "进程切换要更换地址空间，TLB 随之失效，隐式开销更大",
                        "进程切换只需要保存通用寄存器，不需要保存程序计数器",
                        "同一进程内的线程不共享地址空间，因此切换更慢"});

        ReviewItem i2 = reviewItem(uid, os.getId(), chunkWith(osChunks, "退化为先来先服务").getId(),
                "操作系统", names.get(1), 45, 1,
                now.minusDays(3), now.plusDays(1), now.minusDays(5));
        ReviewQuestion q2 = question(i2.getId(),
                "在时间片轮转调度中，若时间片取得过大，会发生什么？", "B",
                "时间片过大使得每个进程都能在一个时间片内完成，轮转调度就退化为先来先服务（FCFS）；"
                        + "时间片过小则上下文切换开销占比上升、吞吐量下降。",
                new String[]{
                        "上下文切换开销显著上升",
                        "调度退化为先来先服务（FCFS）",
                        "系统吞吐量必然上升",
                        "进程会因饥饿而永远得不到执行"});

        ReviewItem i3 = reviewItem(uid, tcp.getId(), chunkWith(tcpChunks, "为什么需要三次").getId(),
                "计算机网络", names.get(2), 75, 3,
                now.minusDays(1), now.plusDays(3), now.minusDays(5));
        ReviewQuestion q3 = question(i3.getId(),
                "TCP 建立连接时采用三次握手而不是两次，主要原因是？", "C",
                "第三次握手的 ACK 让服务端确认客户端已收到自己的初始序号 y；"
                        + "同时避免网络中滞留的历史连接请求让服务端在两次握手时错误地建立连接。",
                new String[]{
                        "为了加快连接建立的速度",
                        "为了协商后续使用的加密算法",
                        "为了同步双方初始序号，并防止失效的历史连接请求让服务端错误建立连接",
                        "因为客户端必须等待服务端先发送数据才能确认"});

        // 一次历史复习作答：3 题，答对 2 题（供复习页与统计有数据）
        OffsetDateTime sessionAt = now.minusDays(1).minusMinutes(25);
        ReviewSession s = new ReviewSession();
        s.setUserId(uid);
        s.setTotal(3);
        s.setAnswered(3);
        s.setCorrectCount(2);
        s.setStartedAt(sessionAt);
        s.setFinishedAt(sessionAt.plusMinutes(6));
        reviewSessionMapper.insert(s);

        answer(s.getId(), q1.getId(), "B", true, false, sessionAt.plusMinutes(1));
        answer(s.getId(), q2.getId(), "A", false, true, sessionAt.plusMinutes(3));
        answer(s.getId(), q3.getId(), "C", true, false, sessionAt.plusMinutes(5));
    }

    private ReviewItem reviewItem(Long uid, Long docId, Long chunkId, String subject, String name,
                                  int mastery, int reviewCount, OffsetDateTime lastReviewedAt,
                                  OffsetDateTime dueAt, OffsetDateTime createdAt) {
        ReviewItem item = new ReviewItem();
        item.setUserId(uid);
        item.setDocumentId(docId);
        item.setChunkId(chunkId);
        item.setSubject(subject);
        item.setName(name);
        item.setMastery(mastery);
        item.setReviewCount(reviewCount);
        item.setLastReviewedAt(lastReviewedAt);
        item.setDueAt(dueAt);
        item.setCreatedAt(createdAt);
        reviewItemMapper.insert(item);
        return item;
    }

    private ReviewQuestion question(Long itemId, String stem, String correctKey,
                                    String explanation, String[] options) {
        ReviewQuestion q = new ReviewQuestion();
        q.setReviewItemId(itemId);
        q.setType("SINGLE");
        q.setStem(stem);
        q.setCorrectKey(correctKey);
        q.setExplanation(explanation);
        // 演示种子是固定题：标 SEED，学生取题时会优先按资料重新生成
        q.setOrigin("SEED");
        q.setCreatedAt(OffsetDateTime.now());
        reviewQuestionMapper.insert(q);

        String[] keys = {"A", "B", "C", "D"};
        for (int i = 0; i < options.length; i++) {
            ReviewOption o = new ReviewOption();
            o.setQuestionId(q.getId());
            o.setOptionKey(keys[i]);
            o.setContent(options[i]);
            o.setSeq(i + 1);
            reviewOptionMapper.insert(o);
        }
        return q;
    }

    private void answer(Long sessionId, Long questionId, String chosenKey, boolean correct,
                        boolean usedHint, OffsetDateTime at) {
        ReviewAnswer a = new ReviewAnswer();
        a.setSessionId(sessionId);
        a.setQuestionId(questionId);
        a.setChosenKey(chosenKey);
        a.setCorrect(correct);
        a.setSkipped(false);
        a.setUsedHint(usedHint);
        a.setAnsweredAt(at);
        reviewAnswerMapper.insert(a);
    }

    /* ==================== 历史曲线 ==================== */

    /** 最近 7 天的干预历史（没有对应消息，用于统计页把曲线画满） */
    private void seedHelpHistory(Long uid) {
        if (helpEventMapper.selectCount(Wrappers.<HelpEvent>lambdaQuery()
                .eq(HelpEvent::getUserId, uid)
                .likeRight(HelpEvent::getReason, "演示历史")) > 0) {
            return;
        }
        int[] daysAgo = {6, 5, 5, 4, 3, 2, 1, 1, 0};
        String[] levels = {"L2", "L3", "L2", "L1", "L2", "L3", "L1", "L2", "L2"};
        String[] rules = {"REPEAT_ASK", "FALLBACK", "FIRST_ASK", "ASKED_FOR_ANSWER",
                "REPEAT_ASK", "FALLBACK", "ASKED_FOR_ANSWER", "FIRST_ASK", "REPEAT_ASK"};
        Boolean[] helpful = {true, true, false, true, true, null, true, false, null};
        Boolean[] resolved = {true, false, false, true, true, null, true, false, null};
        OffsetDateTime now = OffsetDateTime.now();
        for (int i = 0; i < daysAgo.length; i++) {
            helpEvent(uid, null, levels[i], rules[i], "演示历史：学习曲线样本",
                    helpful[i], resolved[i], now.minusDays(daysAgo[i]).minusMinutes(i * 7L));
        }
    }

    /* ==================== 待办 ==================== */

    private void seedTodos(Long uid) {
        todo(uid, "重做进程与线程的错题（1 道）", false, "演示种子", OffsetDateTime.now().plusDays(1));
        todo(uid, "读完 TCP 拥塞控制提纲", true, "演示种子", null);
    }

    private void todo(Long uid, String title, boolean done, String source, OffsetDateTime dueAt) {
        if (todoMapper.selectCount(Wrappers.<TodoItem>lambdaQuery()
                .eq(TodoItem::getUserId, uid)
                .eq(TodoItem::getTitle, title)) > 0) {
            return;
        }
        TodoItem t = new TodoItem();
        t.setUserId(uid);
        t.setTitle(title);
        t.setDone(done);
        t.setSource(source);
        t.setDueAt(dueAt);
        t.setCreatedAt(OffsetDateTime.now());
        t.setUpdatedAt(OffsetDateTime.now());
        todoMapper.insert(t);
    }
}
