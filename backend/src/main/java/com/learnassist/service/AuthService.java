package com.learnassist.service;

import com.learnassist.model.dto.ChangePasswordDTO;
import com.learnassist.model.dto.LoginDTO;
import com.learnassist.model.dto.RegisterDTO;
import com.learnassist.model.dto.ResetPasswordDTO;
import com.learnassist.model.dto.UpdateProfileDTO;
import com.learnassist.model.vo.AuthResultVO;
import com.learnassist.model.vo.AuthUserVO;

/**
 * 账号与鉴权。
 */
public interface AuthService {

    AuthResultVO login(LoginDTO dto);

    /** 本地免登录（单机版）：返回本地默认用户的登录态；账号不存在时自动创建 */
    AuthResultVO localLogin();

    AuthResultVO register(RegisterDTO dto);

    /** 当前登录用户 */
    AuthUserVO me();

    AuthUserVO updateProfile(UpdateProfileDTO dto);

    void changePassword(ChangePasswordDTO dto);

    /** 发送找回密码验证码 */
    void sendResetCode(String target);

    void resetPassword(ResetPasswordDTO dto);

    void logout();

    /** 当前登录用户 id，供其它 Service 使用 */
    Long currentUserId();
}
