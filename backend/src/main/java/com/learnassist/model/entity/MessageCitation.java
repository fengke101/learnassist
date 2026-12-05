package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 回答里引用到的知识块（对应 message_citation）。 */
@Data
@TableName("message_citation")
public class MessageCitation {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long messageId;

    private Long chunkId;

    private Integer seq;

    /** 展示用锚点，如 p.37 或 12:35 */
    private String anchorText;
}
