package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * AI 生成的产物（对应 ai_artifact）：学习文件、文档总结、练习卷。
 *
 * <p>和用户上传的 document 分开存：AI 自己写的内容不该回流成检索依据，
 * 但学生可以随时查看、下载。
 */
@Data
@TableName("ai_artifact")
public class AiArtifact {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long conversationId;

    /** 产生它的那条助手消息；工具在生成过程中先落库，回答落库后再回填 */
    private Long messageId;

    /** file / summary / quiz */
    private String kind;

    private String title;

    /** md / txt */
    private String format;

    private String content;

    private OffsetDateTime createdAt;
}
