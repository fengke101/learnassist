package com.learnassist.model.vo;

import lombok.Data;

import java.time.OffsetDateTime;

/** 当前登录用户（字段对齐前端 AuthUser 类型） */
@Data
public class AuthUserVO {

    private Long id;
    private String username;
    private String email;
    private String initials;
    private OffsetDateTime createdAt;
}
