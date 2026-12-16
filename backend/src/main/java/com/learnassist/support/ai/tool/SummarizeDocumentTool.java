package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.mapper.ConversationMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.AiArtifact;
import com.learnassist.model.entity.Conversation;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.service.ArtifactService;
import com.learnassist.support.ai.PipelineContext;
import com.learnassist.support.ai.generate.ChatGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 提炼文档总结（有副作用的工具）。
 *
 * <p>读取文档的知识块（最多 5000 字）→ 调一次模型写成结构化 Markdown →
 * 保存成 ai_artifact（kind=summary），学生可在回答下方查看/下载。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SummarizeDocumentTool implements AgentTool {

    private static final int MAX_SOURCE_CHARS = 5000;

    private final DocumentMapper documentMapper;
    private final DocumentChunkMapper chunkMapper;
    private final ConversationMapper conversationMapper;
    private final ArtifactService artifactService;
    private final ChatGenerator generator;

    private static final String SYSTEM = """
            你是学习助手，负责把学生资料提炼成一份可复习的 Markdown 笔记。
            要求：
            1. 只用资料里的内容，不要编造资料里没有的事实；资料不足时直说。
            2. 结构固定：## 核心概念 / ## 关键要点 / ## 易错点 / ## 复习建议。
            3. 保留关键术语、公式与英文缩写的原文写法。
            4. 中文，简洁，总长 500~1200 字。只输出 Markdown 正文，不要额外解释。
            """;

    @Override
    public String label() {
        return "提炼文档总结";
    }

    @Override
    public ToolSpec spec() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("documentId", Map.of("type", "integer",
                "description", "要总结的文档 id（可先用 list_documents 查看）；不传则使用当前对话挂载的文档"));
        props.put("focus", Map.of("type", "string",
                "description", "可选：重点关注的内容，例如「进程调度」"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        return new ToolSpec("summarize_document",
                "把学生的一份文档提炼成结构化总结（核心概念/关键要点/易错点/复习建议），保存为可查看下载的 Markdown 文件。不知道文档 id 时先用 list_documents。",
                schema);
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        JsonNode args = ToolArgs.parse(arguments);
        Document doc = resolveDoc(ctx, args);
        if (doc == null) {
            ctx.addToolAction(ToolAction.fail("summarize_document", label(), "没有找到可总结的文档"));
            return "没有找到可总结的文档：请先调用 list_documents 查看文档 id，再在 documentId 里填上；或让学生给当前对话挂一份资料。";
        }

        List<DocumentChunk> chunks = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                .eq(DocumentChunk::getDocumentId, doc.getId())
                .orderByAsc(DocumentChunk::getId)
                .last("limit 60"));
        StringBuilder source = new StringBuilder();
        for (DocumentChunk c : chunks) {
            String content = c.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            if (source.length() >= MAX_SOURCE_CHARS) {
                break;
            }
            int room = MAX_SOURCE_CHARS - source.length();
            source.append(content.length() <= room ? content : content.substring(0, Math.max(0, room)));
            source.append("\n\n");
        }
        if (source.length() == 0) {
            ctx.addToolAction(ToolAction.fail("summarize_document", label(),
                    "《" + doc.getTitle() + "》还没有可用的正文"));
            return "《" + doc.getTitle() + "》还没有解析出可用的正文（状态：" + doc.getStatus() + "），暂时无法总结。";
        }

        String focus = ToolArgs.text(args, "focus");
        String user = "资料《" + doc.getTitle() + "》"
                + (doc.getDocType() == null ? "" : "（" + doc.getDocType() + "）")
                + (focus.isEmpty() ? "" : "，重点关注：" + focus)
                + "\n----\n" + source;

        StringBuilder out = new StringBuilder();
        try {
            generator.stream(new ChatGenerator.GenerateRequest(ctx.getEndpoint(), SYSTEM, user, 0.3, 1000),
                    out::append, u -> { });
        } catch (Exception e) {
            log.warn("文档总结调用模型失败：{}", e.getMessage());
            ctx.addToolAction(ToolAction.fail("summarize_document", label(), "总结生成失败（模型调用失败）"));
            return "总结生成失败（模型调用失败：" + e.getMessage() + "），没有生成文件。";
        }
        String md = out.toString().trim();
        if (md.isEmpty()) {
            ctx.addToolAction(ToolAction.fail("summarize_document", label(), "总结生成失败（模型没有返回内容）"));
            return "总结生成失败（模型没有返回内容），没有生成文件。";
        }

        AiArtifact a = artifactService.save(ctx.getUserId(), ctx.getConversationId(), "summary",
                "《" + ToolArgs.cut(doc.getTitle(), 50) + "》总结", "md", md);
        ctx.addToolAction(new ToolAction("summarize_document", label(),
                "已提炼《" + doc.getTitle() + "》为总结文件", List.of(a.getId())));
        return "已生成总结文件《" + a.getTitle() + "》（id=" + a.getId() + "，约 " + md.length()
                + " 字）。下面是总结正文；回答时请提炼要点告诉学生，并说明文件已生成：\n" + ToolArgs.cut(md, 1400);
    }

    private Document resolveDoc(PipelineContext ctx, JsonNode args) {
        Long docId = ToolArgs.longVal(args, "documentId");
        if (docId != null) {
            Document d = documentMapper.selectById(docId);
            if (d != null && ctx.getUserId().equals(d.getUserId())) {
                return d;
            }
            return null;
        }
        if (ctx.getConversationId() != null) {
            Conversation conv = conversationMapper.selectById(ctx.getConversationId());
            if (conv != null && conv.getSourceDocumentId() != null) {
                Document d = documentMapper.selectById(conv.getSourceDocumentId());
                if (d != null && ctx.getUserId().equals(d.getUserId())) {
                    return d;
                }
            }
        }
        return null;
    }
}
