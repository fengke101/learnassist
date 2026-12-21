package com.learnassist.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.common.result.ApiResult;
import com.learnassist.mapper.CourseMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.mapper.IngestTaskMapper;
import com.learnassist.mapper.MessageMapper;
import com.learnassist.mapper.TodoItemMapper;
import com.learnassist.model.entity.Course;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.IngestTask;
import com.learnassist.model.entity.Message;
import com.learnassist.model.entity.TodoItem;
import com.learnassist.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 待办、任务、搜索、课程这四组轻量接口。
 *
 * <p>放在同一个类里是因为每个都只有一两个查询，
 * 拆成四个 Controller 会让文件数膨胀而收益为零。
 * 任何一个长到需要独立逻辑时再拆出去。
 */
@Tag(name = "其它", description = "待办 / 任务 / 搜索 / 课程")
@RestController
@RequiredArgsConstructor
public class MiscController {

    private final TodoItemMapper todoMapper;
    private final IngestTaskMapper taskMapper;
    private final CourseMapper courseMapper;
    private final DocumentMapper documentMapper;
    private final MessageMapper messageMapper;
    private final com.learnassist.mapper.DocumentChunkMapper chunkMapper;
    private final AuthService authService;

    /* ==================== 待办 ==================== */

    @Operation(summary = "待办列表")
    @GetMapping("/api/todos")
    public ApiResult<List<Map<String, Object>>> todos() {
        Long uid = authService.currentUserId();
        var list = todoMapper.selectList(Wrappers.<TodoItem>lambdaQuery()
                .eq(TodoItem::getUserId, uid)
                .orderByAsc(TodoItem::getDone)
                .orderByDesc(TodoItem::getCreatedAt));

        return ApiResult.ok(list.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("title", t.getTitle());
            m.put("done", t.getDone());
            m.put("source", t.getSource());
            m.put("dueLabel", t.getDueAt() == null ? null : t.getDueAt().toString());
            return m;
        }).toList());
    }

    @Operation(summary = "勾选/取消待办")
    @PatchMapping("/api/todos/{id}/toggle")
    public ApiResult<Void> toggleTodo(@PathVariable Long id) {
        Long uid = authService.currentUserId();
        TodoItem t = todoMapper.selectById(id);
        if (t == null || !uid.equals(t.getUserId())) {
            return ApiResult.ok();
        }
        TodoItem patch = new TodoItem();
        patch.setId(id);
        patch.setDone(!Boolean.TRUE.equals(t.getDone()));
        patch.setUpdatedAt(OffsetDateTime.now());
        todoMapper.updateById(patch);
        return ApiResult.ok();
    }

    @Operation(summary = "新建待办")
    @PostMapping("/api/todos")
    public ApiResult<Map<String, Object>> createTodo(@RequestBody Map<String, Object> body) {
        Long uid = authService.currentUserId();
        TodoItem t = new TodoItem();
        t.setUserId(uid);
        t.setTitle(String.valueOf(body.getOrDefault("title", "新待办")));
        t.setDone(false);
        t.setSource(body.get("source") == null ? null : String.valueOf(body.get("source")));
        t.setCreatedAt(OffsetDateTime.now());
        t.setUpdatedAt(OffsetDateTime.now());
        todoMapper.insert(t);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("title", t.getTitle());
        m.put("done", false);
        return ApiResult.ok(m);
    }

    /* ==================== 任务 ==================== */

    @Operation(summary = "进行中的任务")
    @GetMapping("/api/tasks/running")
    public ApiResult<List<Map<String, Object>>> runningTasks() {
        return ApiResult.ok(tasksByStatus(authService.currentUserId(), List.of("PENDING", "RUNNING")));
    }

    @Operation(summary = "全部任务")
    @GetMapping("/api/tasks")
    public ApiResult<List<Map<String, Object>>> allTasks() {
        return ApiResult.ok(tasksByStatus(authService.currentUserId(),
                List.of("PENDING", "RUNNING", "DONE", "FAILED", "CANCELLED")));
    }

    @Operation(summary = "取消任务")
    @PostMapping("/api/tasks/{id}/cancel")
    public ApiResult<Void> cancelTask(@PathVariable Long id) {
        Long uid = authService.currentUserId();
        IngestTask t = taskMapper.selectById(id);
        if (t == null || !uid.equals(t.getUserId())) {
            return ApiResult.ok();
        }
        IngestTask patch = new IngestTask();
        patch.setId(id);
        patch.setStatus("CANCELLED");
        patch.setFinishedAt(OffsetDateTime.now());
        taskMapper.updateById(patch);
        return ApiResult.ok();
    }

    private List<Map<String, Object>> tasksByStatus(Long uid, List<String> statuses) {
        var list = taskMapper.selectList(Wrappers.<IngestTask>lambdaQuery()
                .eq(IngestTask::getUserId, uid)
                .in(IngestTask::getStatus, statuses)
                .orderByDesc(IngestTask::getCreatedAt)
                .last("limit 20"));

        return list.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.getId());
            m.put("title", taskTitle(t));
            m.put("status", t.getStatus());
            m.put("progress", t.getProgress() == null ? 0 : t.getProgress());
            return m;
        }).toList();
    }

    private String taskTitle(IngestTask t) {
        Document d = t.getDocumentId() == null ? null : documentMapper.selectById(t.getDocumentId());
        String name = d == null ? "文档" : d.getTitle();
        String type = switch (t.getTaskType() == null ? "" : t.getTaskType()) {
            case "PARSE" -> "解析";
            case "EMBED" -> "向量化";
            case "OCR" -> "识别";
            case "ASR" -> "转写";
            default -> "处理";
        };
        return type + " · " + name;
    }

    /* ==================== 搜索 ==================== */

    @Operation(summary = "全局搜索")
    @GetMapping("/api/search")
    public ApiResult<List<Map<String, Object>>> search(@RequestParam(name = "q", required = false) String q) {
        Long uid = authService.currentUserId();
        if (q == null || q.isBlank()) {
            return ApiResult.ok(List.of());
        }
        String kw = q.trim();
        List<Map<String, Object>> out = new ArrayList<>();

        // 文档标题
        documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                        .eq(Document::getUserId, uid)
                        .like(Document::getTitle, kw)
                        .last("limit 6"))
                .forEach(d -> out.add(item("DOC", d.getId(), d.getTitle(), "文档")));

        // 会话标题
        messageMapper.selectList(Wrappers.<Message>lambdaQuery()
                        .eq(Message::getRole, "USER")
                        .like(Message::getContent, kw)
                        .inSql(Message::getConversationId,
                                "select id from conversation where user_id = " + uid)
                        .last("limit 6"))
                .forEach(m -> out.add(item("CHAT", m.getConversationId(),
                        abbreviate(m.getContent()), "对话")));

        return ApiResult.ok(out);
    }

    private Map<String, Object> item(String type, Long id, String title, String kind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("id", id);
        m.put("title", title);
        m.put("kind", kind);
        return m;
    }

    private String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replaceAll("\\s+", " ");
        return one.length() <= 40 ? one : one.substring(0, 40) + "…";
    }

    /* ==================== 概念脉络 ==================== */

    @Operation(summary = "概念脉络：术语出现在几份资料里")
    @GetMapping("/api/concepts")
    public ApiResult<List<Map<String, Object>>> concepts(
            @RequestParam(defaultValue = "40") int limit) {
        Long uid = authService.currentUserId();
        var rows = chunkMapper.conceptStats(uid, Math.max(1, Math.min(limit, 200)));
        return ApiResult.ok(rows.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("concept", r.get("concept"));
            m.put("docCount", ((Number) r.get("doc_count")).intValue());
            return m;
        }).toList());
    }

    @Operation(summary = "某概念出现在哪些文档")
    @GetMapping("/api/concepts/{concept}/documents")
    public ApiResult<List<Map<String, Object>>> conceptDocs(@PathVariable String concept) {
        Long uid = authService.currentUserId();
        var rows = chunkMapper.conceptDocs(uid, concept);
        return ApiResult.ok(rows.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("docId", r.get("docId"));
            m.put("docTitle", r.get("docTitle"));
            m.put("firstPage", r.get("firstPage"));
            return m;
        }).toList());
    }

    /* ==================== 课程 ==================== */

    @Operation(summary = "课程列表")
    @GetMapping("/api/documents/courses")
    public ApiResult<List<Map<String, Object>>> courses() {
        Long uid = authService.currentUserId();
        var list = courseMapper.selectList(Wrappers.<Course>lambdaQuery()
                .eq(Course::getUserId, uid)
                .orderByAsc(Course::getName));

        return ApiResult.ok(list.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            Long cnt = documentMapper.selectCount(Wrappers.<Document>lambdaQuery()
                    .eq(Document::getUserId, uid).eq(Document::getCourseId, c.getId()));
            m.put("docCount", cnt == null ? 0 : cnt.intValue());
            return m;
        }).toList());
    }
}