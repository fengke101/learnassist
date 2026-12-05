package com.learnassist.support.ai.retrieve;

import com.learnassist.mapper.DocumentChunkMapper;
import com.learnassist.support.ai.PipelineContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 关键词检索。
 *
 * <p>做法：把问题拆成三段关键词，分别做 ILIKE 匹配，命中的越多分越高。
 * 之所以不用 pg_trgm，见 {@link DocumentChunkMapper#searchByKeyword} 的说明。
 *
 * <p>检索失败不抛异常——没找到依据时让模型在"无依据"前提下作答，
 * 比整条回答失败要好。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KeywordRetriever implements Retriever {

    /** 中文标点与英文标点都算分隔符 */
    private static final Pattern SEPARATOR = Pattern.compile(
            "[\\s\\p{Punct}，。？！、；：\u201c\u201d\u2018\u2019（）【】《》]+");

    /** 疑问句式里没有检索价值的成分 */
    private static final Pattern FILLER = Pattern.compile(
            "(什么是|是什么|为什么|怎么样|如何|请问|一下|帮我|我想|知道|的|了|吗|呢|吧|？|。|，)");

    private final DocumentChunkMapper chunkMapper;

    @Override
    public String name() {
        return "keyword";
    }

    @Override
    public List<RetrievalHit> retrieve(PipelineContext ctx, int limit) {
        List<String> keywords = extractKeywords(ctx.getQuestion());
        if (keywords.isEmpty()) {
            return List.of();
        }

        // 不足三段时用最后一段补齐，避免 SQL 里出现 null
        String p1 = like(keywords.get(0));
        String p2 = like(keywords.size() > 1 ? keywords.get(1) : keywords.get(0));
        String p3 = like(keywords.size() > 2 ? keywords.get(2) : keywords.get(keywords.size() - 1));

        try {
            List<RetrievalHit> hits = chunkMapper.searchByKeyword(ctx.getUserId(), p1, p2, p3, limit);
            log.debug("关键词检索 {} 命中 {} 条", keywords, hits.size());
            return hits;
        } catch (Exception e) {
            log.warn("关键词检索失败，按无依据处理：{}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 提取关键词：去标点、去疑问虚词后按片段长度排序，取前三个。
     *
     * <p>没有引入分词器——对短问句来说，去掉虚词后的整段就是最好的关键词。
     */
    static List<String> extractKeywords(String question) {
        if (question == null || question.isBlank()) {
            return List.of();
        }
        String cleaned = FILLER.matcher(question).replaceAll(" ");

        List<String> parts = new ArrayList<>();
        for (String p : SEPARATOR.split(cleaned)) {
            String t = p.trim();
            if (t.length() >= 2) {
                parts.add(t);
            }
        }
        if (parts.isEmpty()) {
            // 整句都很短时，退化成用原句匹配
            String whole = SEPARATOR.matcher(question).replaceAll("").trim();
            return whole.length() >= 2 ? List.of(whole) : List.of();
        }
        parts.sort((a, b) -> Integer.compare(b.length(), a.length()));
        return parts.size() > 3 ? parts.subList(0, 3) : parts;
    }

    private String like(String keyword) {
        return "%" + keyword + "%";
    }
}
