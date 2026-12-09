package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.DocumentChunk;
import com.learnassist.support.ai.retrieve.RetrievalHit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DocumentChunkMapper extends BaseMapper<DocumentChunk> {

    /**
     * 关键词检索。
     *
     * <p>为什么不用 pg_trgm：实测在 {@code locale=C} 的库上
     * {@code show_trgm('时间片轮转')} 返回空数组——pg_trgm 在 C locale 下
     * 不切分中文，{@code %} 操作符和 similarity() 恒为 0。
     * 要真正用起来得把库重建到 C.UTF-8 或引入 zhparser，首版先用 ILIKE。
     *
     * <p>打分方式：命中的关键词越多分越高，同样命中数时短文本优先
     * （短文本通常更聚焦）。
     *
     * <p>TODO 向量检索：文档接入后用 {@code <=>} 与这里的结果做 RRF 融合。
     */
    @Select("""
            SELECT c.id AS chunk_id,
                   c.document_id,
                   d.title AS doc_title,
                   c.content,
                   c.page_no,
                   c.audio_start_ms,
                   (CASE WHEN c.content ILIKE #{p1} THEN 3 ELSE 0 END
                  + CASE WHEN c.content ILIKE #{p2} THEN 2 ELSE 0 END
                  + CASE WHEN c.content ILIKE #{p3} THEN 1 ELSE 0 END)::float AS score
            FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND d.status = 'READY'
              AND c.review_state <> 'REJECTED'
              AND (c.content ILIKE #{p1} OR c.content ILIKE #{p2} OR c.content ILIKE #{p3})
            ORDER BY score DESC, length(c.content) ASC
            LIMIT #{limit}
            """)
    List<RetrievalHit> searchByKeyword(@Param("userId") Long userId,
                                       @Param("p1") String p1,
                                       @Param("p2") String p2,
                                       @Param("p3") String p3,
                                       @Param("limit") int limit);

    /**
     * 向量检索。{@code <=>} 是 pgvector 的余弦距离操作符，MP 的 Wrapper 生成不了，
     * 必须原生 SQL。参数传 '[1,2,3]' 字符串，PG 自己转 vector。
     *
     * <p>只查与查询向量同一模型的 embedding——换过嵌入模型的数据不能混着比。
     */
    @Select("""
            SELECT c.id AS chunk_id,
                   c.document_id,
                   d.title AS doc_title,
                   c.content,
                   c.page_no,
                   c.audio_start_ms,
                   (1 - (e.embedding <=> #{vec}::vector))::float AS score
            FROM document_embedding e
            JOIN document_chunk c ON c.id = e.chunk_id
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND d.status = 'READY'
              AND c.review_state <> 'REJECTED'
              AND e.model_key = #{modelKey}
            ORDER BY e.embedding <=> #{vec}::vector
            LIMIT #{limit}
            """)
    List<RetrievalHit> searchByVector(@Param("userId") Long userId,
                                      @Param("vec") String vec,
                                      @Param("modelKey") String modelKey,
                                      @Param("limit") int limit);
}