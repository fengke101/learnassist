package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.MessageCitation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface MessageCitationMapper extends BaseMapper<MessageCitation> {

    /**
     * 批量取 chunk 对应的文档标题。
     *
     * <p>别名用双引号包住以保留驼峰——Map 结果不受 mapUnderscoreToCamelCase 影响。
     */
    @Select("""
            <script>
            SELECT c.id AS "chunkId", c.document_id AS "docId", d.title AS "docTitle"
            FROM document_chunk c
            JOIN document d ON d.id = c.document_id
            WHERE c.id IN
            <foreach collection="chunkIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> selectChunkTitles(@Param("chunkIds") List<Long> chunkIds);
}
