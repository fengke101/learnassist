package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 查看学生的资料清单。
 *
 * <p>总结文档 / 出题 / 生成文件之前，模型得先知道学生有哪些文档、id 是多少。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListDocumentsTool implements AgentTool {

    private final DocumentMapper documentMapper;

    @Override
    public String label() {
        return "查看资料清单";
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec("list_documents",
                "列出学生资料库里的文档（id、标题、类型、状态、页数/时长）。当需要知道学生有哪些文档可以用来总结、出题或查阅时调用。",
                Map.of("type", "object", "properties", Map.of()));
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        List<Document> docs = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                .eq(Document::getUserId, ctx.getUserId())
                .orderByDesc(Document::getUpdatedAt)
                .orderByDesc(Document::getId)
                .last("limit 30"));
        if (docs.isEmpty()) {
            return "这个学生还没有上传任何资料。可以建议他先上传课件或讲义。";
        }
        StringBuilder sb = new StringBuilder("学生的资料（共 ").append(docs.size()).append(" 份）：\n");
        for (Document d : docs) {
            sb.append('#').append(d.getId()).append(" 《").append(d.getTitle()).append("》 ")
                    .append(d.getDocType() == null ? "未知类型" : d.getDocType())
                    .append(" · ").append(statusLabel(d.getStatus()));
            if (d.getPageCount() != null && d.getPageCount() > 0) {
                sb.append(" · ").append(d.getPageCount()).append(" 页");
            }
            if (d.getDurationSec() != null && d.getDurationSec() > 0) {
                sb.append(" · ").append(d.getDurationSec()).append(" 秒");
            }
            if (d.getChunkCount() != null && d.getChunkCount() > 0) {
                sb.append(" · ").append(d.getChunkCount()).append(" 个知识块");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String statusLabel(String s) {
        if (s == null) {
            return "未知";
        }
        return switch (s) {
            case "READY" -> "已就绪";
            case "PARSING", "EMBEDDING", "UPLOADING" -> "解析中";
            case "FAILED" -> "解析失败";
            default -> s;
        };
    }
}
