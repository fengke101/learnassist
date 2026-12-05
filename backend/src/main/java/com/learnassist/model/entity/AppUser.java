package com.learnassist.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/** 用户（对应 app_user）。passwordHash 是 BCrypt 结果，永不出现在任何返回值里。 */
@Data
@TableName("app_user")
public class AppUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    private String email;

    private String passwordHash;

    /** 头像显示文字 */
    private String initials;

    /** ACTIVE / DISABLED / DELETED */
    private String status;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
