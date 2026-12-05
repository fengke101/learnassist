package com.learnassist.model.vo;

import lombok.Data;

/** 登录/注册的结果（字段对齐前端 AuthResult 类型） */
@Data
public class AuthResultVO {

    private String accessToken;

    /** 首版与 accessToken 同值，刷新机制留待后续 */
    private String refreshToken;

    /** 有效期秒数 */
    private Integer expiresIn;

    private AuthUserVO user;
}
