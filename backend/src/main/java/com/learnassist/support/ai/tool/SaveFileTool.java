package com.learnassist.support.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.learnassist.model.entity.AiArtifact;
import com.learnassist.service.ArtifactService;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成文件（有副作用的工具）：把模型写好的学习笔记/提纲/对比表/思维导图保存成可查看、可下载的文件。
 *
 * <p>正文由模型在调用参数里写好；这里只负责校验与落库（ai_artifact，不混入上传文档库）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SaveFileTool implements AgentTool {

    private static final int MAX_CONTENT = 60_000;

    private final ArtifactService artifactService;

    @Override
    public String label() {
        return "生成学习文件";
    }

    @Override
    public ToolSpec spec() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", Map.of("type", "string", "description", "文件名（不带扩展名），一句话，例如「进程调度对比笔记」"));
        props.put("format", Map.of("type", "string", "enum", List.of("md", "txt"), "description", "文件格式，默认 md"));
        props.put("content", Map.of("type", "string", "description", "文件正文，Markdown 或纯文本，由你写好完整内容"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of("title", "content"));
        return new ToolSpec("save_file",
                "把一份学习文件保存到学生的文件里（学习笔记、提纲、对比表、思维导图、错题本等，Markdown/TXT）。保存后学生能在回答下方查看和下载。调用前先把正文写好。",
                schema);
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        JsonNode args = ToolArgs.parse(arguments);
        String title = ToolArgs.oneLine(ToolArgs.text(args, "title"));
        String format = ToolArgs.text(args, "format").toLowerCase();
        if (!"txt".equals(format)) {
            format = "md";
        }
        String content = args.path("content").asText("");
        if (title.isEmpty()) {
            title = "学习笔记";
        }
        if (content.isBlank()) {
            ctx.addToolAction(ToolAction.fail("save_file", label(), "没有提供文件正文，未生成文件"));
            return "没有提供文件正文（content 为空），没有生成文件。请在 content 里放完整的文件正文后再调用一次。";
        }
        if (content.length() > MAX_CONTENT) {
            content = content.substring(0, MAX_CONTENT) + "\n\n…（已截断：超过 " + MAX_CONTENT + " 字符）";
        }

        AiArtifact a = artifactService.save(ctx.getUserId(), ctx.getConversationId(),
                "file", ToolArgs.cut(title, 60), format, content);
        ctx.addToolAction(new ToolAction("save_file", label(),
                "已生成文件《" + a.getTitle() + "." + format + "》", List.of(a.getId())));
        return "已生成文件《" + a.getTitle() + "." + format + "》（id=" + a.getId() + "，"
                + content.length() + " 字符），学生可在回答下方查看、下载。";
    }
}
