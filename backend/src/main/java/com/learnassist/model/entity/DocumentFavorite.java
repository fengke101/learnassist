package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 文档收藏（对应 document_favorite）。 */
@Data
@TableName("document_favorite")
public class DocumentFavorite {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long documentId;

    /** 收藏时间。由数据库默认值 now() 填充，收藏列表按它倒序 */
    private OffsetDateTime createdAt;
}
