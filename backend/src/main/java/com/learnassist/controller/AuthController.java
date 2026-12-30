package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.support.lan.LanAccessUtil;
import com.learnassist.model.dto.ChangePasswordDTO;
import com.learnassist.model.dto.LoginDTO;
import com.learnassist.model.dto.RegisterDTO;
import com.learnassist.model.dto.ResetCodeDTO;
import com.learnassist.model.dto.ResetPasswordDTO;
import com.learnassist.model.dto.UpdateProfileDTO;
import com.learnassist.model.vo.AuthResultVO;
import com.learnassist.model.vo.AuthUserVO;
import com.learnassist.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 账号与鉴权。路径与前端 api/modules/auth.ts 一一对应。
 */
@Tag(name = "账号", description = "登录 / 注册 / 找回密码 / 资料")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "登录")
    @PostMapping("/login")
    public ApiResult<AuthResultVO> login(@Valid @RequestBody LoginDTO dto) {
        return ApiResult.ok(authService.login(dto));
    }

    @Operation(summary = "本地免登录（单机版，仅限本机回环）")
    @PostMapping("/local-login")
    public ApiResult<AuthResultVO> localLogin(HttpServletRequest request) {
        // 本地免登录只对本机有效：局域网/公网通道必须走扫码配对或正常登录
        if (!LanAccessUtil.isLoopbackRequest(request)) {
            throw new BizException(ErrorCode.FORBIDDEN, "本地免登录仅限本机使用");
        }
        return ApiResult.ok(authService.localLogin());
    }

    @Operation(summary = "注册")
    @PostMapping("/register")
    public ApiResult<AuthResultVO> register(@Valid @RequestBody RegisterDTO dto) {
        return ApiResult.ok(authService.register(dto));
    }

    @Operation(summary = "发送找回密码验证码")
    @PostMapping("/reset-code")
    public ApiResult<Map<String, Boolean>> sendResetCode(@Valid @RequestBody ResetCodeDTO dto) {
        authService.sendResetCode(dto.getTarget());
        // 无论账号是否存在都返回 sent=true，避免账号枚举
        return ApiResult.ok(Map.of("sent", true));
    }

    @Operation(summary = "用验证码重置密码")
    @PostMapping("/reset-password")
    public ApiResult<Void> resetPassword(@Valid @RequestBody ResetPasswordDTO dto) {
        authService.resetPassword(dto);
        return ApiResult.ok();
    }

    @Operation(summary = "当前登录用户")
    @GetMapping("/me")
    public ApiResult<AuthUserVO> me() {
        return ApiResult.ok(authService.me());
    }

    @Operation(summary = "更新资料")
    @PutMapping("/profile")
    public ApiResult<AuthUserVO> updateProfile(@RequestBody UpdateProfileDTO dto) {
        return ApiResult.ok(authService.updateProfile(dto));
    }

    @Operation(summary = "修改密码")
    @PostMapping("/change-password")
    public ApiResult<Void> changePassword(@Valid @RequestBody ChangePasswordDTO dto) {
        authService.changePassword(dto);
        return ApiResult.ok();
    }

    @Operation(summary = "退出登录")
    @PostMapping("/logout")
    public ApiResult<Void> logout() {
        authService.logout();
        return ApiResult.ok();
    }
}
