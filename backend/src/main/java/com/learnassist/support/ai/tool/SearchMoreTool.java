package com.learnassist.support.ai.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.mapper.DocumentMapper;
import com.learnassist.model.entity.Document;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 换关键词再检索一次。
 *
 * <p>解决的是真实失败：学生问「进程和线程有什么区别」，课件里写的是
 * 「进程与线程的差异」，第一轮关键词检索没命中，整个回答就只能说"未找到资料"。
 * 模型看到这个工具后，可以自己换个说法再查一遍。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchMoreTool implements AgentTool {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int TOP_K = 5;

    private final DocumentChunkMapper chunkMapper;
    private final DocumentMapper documentMapper;

    @Override
    public String label() {
        return "翻查资料";
    }

    @Override
    public ToolSpec spec() {
        return ToolSpec.ofStringArg(
                "search_more",
                "用不同的关键词再检索一次学生的资料库。当第一轮检索没有找到相关材料，"
                        + "或者你认为换一种说法可能命中时调用。",
                "query", "检索关键词，尽量用课件里可能出现的表述");
    }

    @Override
    public String execute(PipelineContext ctx, String arguments) {
        String query = readQuery(arguments);
        if (query.isBlank()) {
            return "没有提供有效的检索关键词";
        }

        // document_chunk 上不带 userId，得先圈出这个学生的文档
        List<Long> docIds = documentMapper.selectList(Wrappers.<Document>lambdaQuery()
                        .eq(Document::getUserId, ctx.getUserId()))
                .stream().map(Document::getId).toList();
        if (docIds.isEmpty()) {
            return "这个学生还没有上传任何资料，没有可检索的内容。";
        }

        // 和主检索同一套 ILIKE 匹配，只是换了关键词
        List<DocumentChunk> hits = chunkMapper.selectList(Wrappers.<DocumentChunk>lambdaQuery()
                .in(DocumentChunk::getDocumentId, docIds)
                .like(DocumentChunk::getContent, query)
                .last("limit " + TOP_K));

        if (hits.isEmpty()) {
            return "用「" + query + "」没有检索到任何材料。可以再换一个说法，或者直接告诉学生这部分没有课件支撑。";
        }

        Map<Long, String> titles = documentMapper.selectBatchIds(
                        hits.stream().map(DocumentChunk::getDocumentId).distinct().toList())
                .stream().collect(Collectors.toMap(Document::getId, Document::getTitle));

        StringBuilder sb = new StringBuilder("用「" + query + "」检索到 ")
                .append(hits.size()).append(" 段材料：\n");
        int i = 1;
        for (DocumentChunk c : hits) {
            sb.append('[').append(i++).append("] ")
              .append(titles.getOrDefault(c.getDocumentId(), "未知文档"))
              .append(" 第 ").append(c.getPageNo() == null ? "?" : c.getPageNo()).append(" 页：")
              .append(trim(c.getContent(), 200)).append('\n');
        }
        return sb.toString();
    }

    private String readQuery(String arguments) {
        try {
            JsonNode node = MAPPER.readTree(arguments == null ? "{}" : arguments);
            return node.path("query").asText("").trim();
        } catch (Exception e) {
            return arguments == null ? "" : arguments.trim();
        }
    }

    private String trim(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
