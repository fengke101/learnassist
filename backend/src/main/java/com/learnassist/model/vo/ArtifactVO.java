package com.learnassist.model.vo;

import lombok.Data;

import java.time.OffsetDateTime;

/** AI 产物（学习文件 / 文档总结 / 练习卷） */
@Data
public class ArtifactVO {

    private Long id;

    private String title;

    /** file / summary / quiz */
    private String kind;

    /** md / txt */
    private String format;

    private Long messageId;

    private OffsetDateTime createdAt;

    /** 正文：只有详情接口返回；消息列表里不带全文 */
    private String content;
}
