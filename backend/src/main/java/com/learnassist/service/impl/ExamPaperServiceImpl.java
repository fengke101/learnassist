package com.learnassist.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.mapper.CourseMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.ExamPaperMapper;
import com.learnassist.model.entity.Course;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.model.entity.ExamPaper;
import com.learnassist.service.ExamPaperService;
import com.learnassist.support.ai.generate.PaperGenerator;
import com.learnassist.support.ai.generate.QuestionTypes;
import com.learnassist.support.doc.DocumentParser;
import com.learnassist.support.llm.ChatEndpointProvider;
import com.learnassist.support.llm.ResolvedEndpoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 出卷：用课程里已解析的资料 + 可选参考试卷生成试卷，存 exam_paper（结构 + Markdown 正文 + 答案解析）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExamPaperServiceImpl implements ExamPaperService {

    /** 单份参考试卷上限 */
    private static final long MAX_REFERENCE_BYTES = 15L * 1024 * 1024;
    /** 一次出卷最多题数 */
    private static final int MAX_TOTAL_QUESTIONS = 40;

    private final ExamPaperMapper paperMapper;
    private final CourseMapper courseMapper;
    private final DocumentMapper documentMapper;
    private final DocumentChunkMapper chunkMapper;
    private final ChatEndpointProvider endpointProvider;
    private final PaperGenerator paperGenerator;
    /** Spring 会把所有 DocumentParser 实现注入进来，用来解析参考试卷（pdf/docx/pptx/txt/md） */
    private final List<DocumentParser> parsers;

    /* ==================== 查询 ==================== */

    @Override
    public List<Map<String, Object>> list(Long userId) {
        List<ExamPaper> papers = paperMapper.selectList(Wrappers.<ExamPaper>lambdaQuery()
                .eq(ExamPaper::getUserId, userId)
                .orderByDesc(ExamPaper::getCreatedAt)
                .orderByDesc(ExamPaper::getId));
        if (papers.isEmpty()) {
            return List.of();
        }
        Map<Long, String> courseNames = courseMapper.selectList(Wrappers.<Course>lambdaQuery()
                        .eq(Course::getUserId, userId)).stream()
                .collect(Collectors.toMap(Course::getId, Course::getName, (a, b) -> a));
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExamPaper p : papers) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.getId());
            m.put("title", p.getTitle());
            m.put("courseId", p.getCourseId());
            m.put("courseName", p.getCourseId() == null ? null : courseNames.get(p.getCourseId()));
            m.put("referenceTitle", p.getReferenceTitle());
            Map<String, Object> bp = p.getBlueprint() == null ? Map.of() : p.getBlueprint();
            m.put("questionCount", intVal(bp.get("questionCount"), 0));
            m.put("totalScore", intVal(bp.get("totalScore"), 0));
            m.put("durationMinutes", intVal(bp.get("durationMinutes"), 0));
            m.put("createdAt", p.getCreatedAt() == null ? null : p.getCreatedAt().toString());
            out.add(m);
        }
        return out;
    }

    @Override
    public Map<String, Object> detail(Long userId, Long id) {
        ExamPaper p = requireOwned(userId, id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("title", p.getTitle());
        m.put("courseId", p.getCourseId());
        String courseName = null;
        if (p.getCourseId() != null) {
            Course c = courseMapper.selectById(p.getCourseId());
            courseName = c == null ? null : c.getName();
        }
        m.put("courseName", courseName);
        m.put("referenceTitle", p.getReferenceTitle());
        m.put("blueprint", p.getBlueprint() == null ? Map.of() : p.getBlueprint());
        m.put("paperJson", p.getPaperJson() == null ? Map.of() : p.getPaperJson());
        m.put("content", p.getContent());
        m.put("answerContent", p.getAnswerContent());
        m.put("createdAt", p.getCreatedAt() == null ? null : p.getCreatedAt().toString());
        return m;
    }

    @Override
    public ExamPaper requireOwned(Long userId, Long id) {
        ExamPaper p = id == null ? null : paperMapper.selectById(id);
        if (p == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "试卷不存在或已被删除");
        }
        if (!userId.equals(p.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问这份试卷");
        }
        return p;
    }

    /* ==================== 出卷 ==================== */

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generate(Long userId, Map<String, Object> body) {
        Long courseId = longVal(body, "courseId");
        if (courseId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请先选择一门课程");
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "课程不存在");
        }
        if (!userId.equals(course.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权使用这门课程出卷");
        }

        // 题型数量：只认 5 种试卷题型；每种 0~15，总数 1~40
        Map<String, Integer> rawCounts = new LinkedHashMap<>();
        Object countsObj = body == null ? null : body.get("counts");
        if (countsObj instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String t = QuestionTypes.normalize(String.valueOf(e.getKey()));
                if (t == null || !QuestionTypes.PAPER_TYPES.contains(t)) {
                    continue;
                }
                rawCounts.put(t, intVal(e.getValue(), 0));
            }
        }
        LinkedHashMap<String, Integer> typeCounts = new LinkedHashMap<>();
        int totalReq = 0;
        for (String t : QuestionTypes.PAPER_TYPES) {
            int c = rawCounts.getOrDefault(t, 0);
            c = Math.max(0, Math.min(15, c));
            if (c > 0) {
                typeCounts.put(t, c);
                totalReq += c;
            }
        }
        if (totalReq == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "至少选择一种题型并设置数量（单选/多选/判断/填空/简答）");
        }
        if (totalReq > MAX_TOTAL_QUESTIONS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "一次最多生成 " + MAX_TOTAL_QUESTIONS + " 道题，请减少题量");
        }

        // 课程资料：必须已有解析完成的资料
        List<Document> docs = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, userId)
                .eq(Document::getCourseId, courseId)
                .eq(Document::getStatus, "READY")
                .orderByAsc(Document::getId));
        if (docs.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "这门课程还没有解析完成的资料：请先在课程页把已就绪的资料加入资料组，再出卷");
        }
        List<Long> docIds = docs.stream().map(Document::getId).toList();
        List<DocumentChunk> chunks = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                        .in(DocumentChunk::getDocumentId, docIds)
                        .orderByAsc(DocumentChunk::getDocumentId)
                        .orderByAsc(DocumentChunk::getId)
                        .last("limit 300"))
                .stream().filter(c -> c.getContent() != null && !c.getContent().isBlank()).toList();
        if (chunks.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "课程资料里还没有可用的知识块，等解析完成后再出卷");
        }

        ResolvedEndpoint ep = endpointProvider.optional(userId);
        if (ep == null) {
            throw new BizException(ErrorCode.LLM_NOT_CONFIGURED, "需要先配置一个对话模型才能出卷");
        }

        String referenceTitle = str(body, "referenceTitle");
        referenceTitle = referenceTitle == null ? null : referenceTitle.trim();
        if (referenceTitle != null && referenceTitle.isEmpty()) {
            referenceTitle = null;
        }
        if (referenceTitle != null && referenceTitle.length() > 200) {
            referenceTitle = referenceTitle.substring(0, 200);
        }
        String referenceText = str(body, "referenceText");
        referenceText = referenceText == null ? null : referenceText.trim();
        if (referenceText != null && referenceText.length() > 6000) {
            referenceText = referenceText.substring(0, 6000);
        }
        boolean referenceUsed = referenceText != null && !referenceText.isEmpty();

        String title = str(body, "title");
        title = title == null ? "" : title.trim();
        if (title.isEmpty()) {
            title = course.getName() + " · " + LocalDate.now() + " 模拟试卷";
        }
        if (title.length() > 120) {
            title = title.substring(0, 120);
        }

        String materialText = buildMaterial(docs, chunks);
        Map<String, Object> result = paperGenerator.generate(ep, course.getName(), materialText,
                referenceText, typeCounts);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sections = (List<Map<String, Object>>) result.get("sections");
        int questionCount = intVal(result.get("questionCount"), 0);
        if (questionCount == 0 || sections == null || sections.isEmpty()) {
            throw new BizException(ErrorCode.UPSTREAM_TIMEOUT,
                    "试卷生成失败（模型没有返回可用题目），可以稍后重试或换一个模型");
        }
        int totalScore = intVal(result.get("totalScore"), 0);
        int duration = intVal(result.get("durationMinutes"), 90);
        int failed = intVal(result.get("failed"), 0);

        String content = PaperGenerator.renderPaper(title, course.getName(), referenceTitle,
                sections, totalScore, questionCount, duration);
        String answerContent = PaperGenerator.renderAnswers(title, sections);

        Map<String, Object> blueprint = new LinkedHashMap<>();
        blueprint.put("typeCounts", typeCounts);
        blueprint.put("durationMinutes", duration);
        blueprint.put("questionCount", questionCount);
        blueprint.put("totalScore", totalScore);
        blueprint.put("failed", failed);
        blueprint.put("referenceUsed", referenceUsed);
        blueprint.put("referenceTitle", referenceTitle);
        blueprint.put("courseName", course.getName());
        Map<String, Object> paperJson = new LinkedHashMap<>();
        paperJson.put("sections", sections);

        ExamPaper paper = new ExamPaper();
        paper.setUserId(userId);
        paper.setCourseId(courseId);
        paper.setTitle(title);
        paper.setReferenceTitle(referenceTitle);
        paper.setBlueprint(blueprint);
        paper.setPaperJson(paperJson);
        paper.setContent(content);
        paper.setAnswerContent(answerContent);
        paper.setCreatedAt(OffsetDateTime.now());
        paperMapper.insert(paper);
        log.info("试卷已生成 #{}《{}》课程 #{} 题数 {} 总分 {} 题型 {} 参考试卷={} 失败 {}",
                paper.getId(), title, courseId, questionCount, totalScore, typeCounts,
                referenceTitle == null ? "无" : referenceTitle, failed);
        return detail(userId, paper.getId());
    }

    /** 从课程资料拼一段出题依据（按文档尽量均匀抽取，上限约 4200 字） */
    private String buildMaterial(List<Document> docs, List<DocumentChunk> chunks) {
        Map<Long, List<DocumentChunk>> byDoc = new LinkedHashMap<>();
        for (DocumentChunk c : chunks) {
            byDoc.computeIfAbsent(c.getDocumentId(), k -> new ArrayList<>()).add(c);
        }
        int perDoc = Math.max(350, 4200 / Math.max(1, docs.size()));
        StringBuilder sb = new StringBuilder();
        for (Document d : docs) {
            List<DocumentChunk> cs = byDoc.getOrDefault(d.getId(), List.of());
            if (cs.isEmpty()) {
                continue;
            }
            sb.append("《").append(d.getTitle()).append("》\n");
            int used = 0;
            for (DocumentChunk c : cs) {
                if (used >= perDoc || sb.length() >= 4400) {
                    break;
                }
                String text = c.getContent().trim();
                if (text.length() > 700) {
                    text = text.substring(0, 700);
                }
                sb.append(text).append('\n');
                used += text.length();
            }
            sb.append('\n');
        }
        return sb.length() > 4400 ? sb.substring(0, 4400) : sb.toString();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long userId, Long id) {
        ExamPaper p = requireOwned(userId, id);
        paperMapper.deleteById(p.getId());
        log.info("试卷已删除 #{}《{}》", id, p.getTitle());
    }

    /* ==================== 参考试卷解析 ==================== */

    @Override
    public Map<String, Object> parseReference(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择参考试卷文件");
        }
        if (file.getSize() > MAX_REFERENCE_BYTES) {
            throw new BizException(ErrorCode.PARAM_INVALID, "参考试卷文件不能超过 15MB");
        }
        String original = file.getOriginalFilename() == null ? "reference.txt" : file.getOriginalFilename();
        original = original.replaceAll("[\\\\/]", "_");
        String lower = original.toLowerCase();
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot + 1) : "";
        DocumentParser parser = parsers.stream()
                .filter(p -> p.supports().contains(ext))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.PARAM_INVALID,
                        "参考试卷仅支持 pdf / docx / doc / pptx / txt / md 文件；也可以直接粘贴文本"));

        Path tmp = null;
        try {
            tmp = Files.createTempFile("la-reference-", "." + ext);
            Files.write(tmp, file.getBytes());
            DocumentParser.ParsedDocument parsed = parser.parse(tmp);
            StringBuilder sb = new StringBuilder();
            if (parsed != null && parsed.pages() != null) {
                for (DocumentParser.ParsedPage page : parsed.pages()) {
                    if (page.paragraphs() == null) {
                        continue;
                    }
                    for (String para : page.paragraphs()) {
                        if (para != null && !para.isBlank()) {
                            sb.append(para.trim()).append('\n');
                        }
                    }
                }
            }
            String text = sb.toString().trim();
            if (text.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "参考试卷里没有解析出可用文字，请换一份文件或直接粘贴文本");
            }
            if (text.length() > 20000) {
                text = text.substring(0, 20000);
            }
            String title = dot > 0 ? original.substring(0, dot) : original;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("filename", original);
            out.put("title", title);
            out.put("text", text);
            out.put("charCount", text.length());
            log.info("参考试卷已解析：{}（{} 字符）", original, text.length());
            return out;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("参考试卷解析失败 {}：{}", original, e.getMessage());
            throw new BizException(ErrorCode.PARAM_INVALID, "参考试卷解析失败：" + e.getMessage());
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (Exception ignore) {
                    // 临时文件清理失败不影响结果
                }
            }
        }
    }

    /* ==================== 内部 ==================== */

    private static String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return String.valueOf(body.get(key));
    }

    private static Long longVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        Object v = body.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少或错误的 " + key);
        }
    }

    private static int intVal(Object o, int def) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        if (o == null) {
            return def;
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }
}
