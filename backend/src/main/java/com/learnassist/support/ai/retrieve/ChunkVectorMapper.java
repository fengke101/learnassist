package com.learnassist.support.ai.retrieve;

import com.learnassist.model.entity.DocumentChunk;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * document_embedding 的读写。
 *
 * <p>为什么不放进 {@code com.learnassist.mapper}：这张表只服务检索，
 * 没有别的模块会碰它，Mapper 跟着用它的包走更好找。
 * 项目没有 {@code @MapperScan} 限制包名，{@code @Mapper} 注解在本包内同样被扫描到。
 *
 * <p>embedding 列是 pgvector 的 {@code vector(1536)}，MyBatis 生成不了这个类型，
 * 所以统一用 {@code #{vec}::vector} 传字符串字面量，与
 * {@link com.learnassist.mapper.DocumentChunkMapper#searchByVector} 保持同一口径。
 */
@Mapper
public interface ChunkVectorMapper {

    /**
     * 某用户还没算过指定模型向量的知识块。
     *
     * <p>条件与向量检索的 SQL 完全对齐（同 user、同 READY、同 review_state），
     * 避免算了一堆永远检索不到的行。
     */
    @Select("""
            SELECT c.*
            FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND d.status = 'READY'
              AND c.review_state <> 'REJECTED'
              AND NOT EXISTS (SELECT 1 FROM document_embedding e
                              WHERE e.chunk_id = c.id AND e.model_key = #{modelKey})
            ORDER BY c.id
            LIMIT #{limit}
            """)
    List<DocumentChunk> findChunksMissingVector(@Param("userId") Long userId,
                                                @Param("modelKey") String modelKey,
                                                @Param("limit") int limit);

    /** 某用户可检索的 chunk 总数（分母） */
    @Select("""
            SELECT count(*)
            FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND d.status = 'READY'
              AND c.review_state <> 'REJECTED'
            """)
    long countUserChunks(@Param("userId") Long userId);

    /** 校验这些 chunk 是否属于当前用户（防越权写入向量） */
    @Select("""
            <script>
            SELECT c.id FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND c.id IN
              <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Long> findOwnedChunkIds(@Param("userId") Long userId, @Param("ids") List<Long> ids);

    /** 某文档的全部知识块，解析完成后按它整篇算向量 */
    @Select("""
            SELECT c.*
            FROM document_chunk c
            WHERE c.document_id = #{documentId}
              AND c.review_state <> 'REJECTED'
            ORDER BY c.seq
            """)
    List<DocumentChunk> findDocumentChunks(@Param("documentId") Long documentId);

    /** 还差多少块，用来决定要不要做一次补算 */
    @Select("""
            SELECT count(*)
            FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE d.user_id = #{userId}
              AND d.status = 'READY'
              AND c.review_state <> 'REJECTED'
              AND NOT EXISTS (SELECT 1 FROM document_embedding e
                              WHERE e.chunk_id = c.id AND e.model_key = #{modelKey})
            """)
    long countMissing(@Param("userId") Long userId, @Param("modelKey") String modelKey);

    /**
     * 重算前先清掉同模型旧向量。
     *
     * <p>表上没有 (chunk_id, model_key) 唯一约束（建表时向量还不落地，没必要），
     * 所以幂等只能靠"先删后插"，不能指望 ON CONFLICT。
     */
    @Delete("""
            <script>
            DELETE FROM document_embedding
            WHERE model_key = #{modelKey}
              AND chunk_id IN
              <foreach collection="chunkIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int deleteByChunkIds(@Param("chunkIds") List<Long> chunkIds,
                         @Param("modelKey") String modelKey);

    /**
     * 批量写入向量。
     *
     * <p>rows 里每项是 {@code {chunkId, vec}}，vec 是 pgvector 字面量字符串；
     * 用 Map 而不是 record 是因为 MyBatis 的 foreach 走 OGNL，对 record 的访问器
     * （{@code chunkId()} 而非 {@code getChunkId()}）识别不了。
     */
    @Insert("""
            <script>
            INSERT INTO document_embedding (chunk_id, model_key, dim, embedding)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.chunkId}, #{modelKey}, #{dim}, #{row.vec}::vector)
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<Map<String, Object>> rows,
                    @Param("modelKey") String modelKey,
                    @Param("dim") int dim);
}
