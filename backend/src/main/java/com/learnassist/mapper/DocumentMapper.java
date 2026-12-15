package com.learnassist.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.learnassist.model.entity.Document;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocumentMapper extends BaseMapper<Document> {

    /** 资料最多的用户：单机免登录接管时优先挑他，避免一进来看到空资料库 */
    @Select("SELECT user_id FROM document GROUP BY user_id ORDER BY count(*) DESC, user_id ASC LIMIT 1")
    Long findTopDocumentOwner();
}
