package com.learnassist.common.exception;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.learnassist.common.result.ApiResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ApiResult<Void> handleBiz(BizException e) {
        log.warn("[biz] {}", e.getMessage());
        return ApiResult.fail(e.getCode(), e.getMessage());
    }

    /** Sa-Token：未登录 / token 过期 */
    @ExceptionHandler(NotLoginException.class)
    public ApiResult<Void> handleNotLogin(NotLoginException e) {
        log.debug("[auth] 未登录: {}", e.getMessage());
        String msg = switch (e.getType()) {
            case NotLoginException.NOT_TOKEN -> "请先登录";
            case NotLoginException.INVALID_TOKEN, NotLoginException.TOKEN_TIMEOUT -> "登录已过期，请重新登录";
            case NotLoginException.BE_REPLACED -> "账号已在别处登录";
            case NotLoginException.KICK_OUT -> "账号已被强制下线";
            default -> "请先登录";
        };
        int code = NotLoginException.TOKEN_TIMEOUT == e.getType()
                ? ErrorCode.TOKEN_EXPIRED : ErrorCode.UNAUTHORIZED;
        return ApiResult.fail(code, msg);
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
    public ApiResult<Void> handleNoPermission(Exception e) {
        log.warn("[auth] 无权限: {}", e.getMessage());
        return ApiResult.fail(ErrorCode.FORBIDDEN, "没有权限执行该操作");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResult<Void> handleValidation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .orElse("参数不合法");
        return ApiResult.fail(ErrorCode.PARAM_INVALID, msg);
    }

    @ExceptionHandler(Exception.class)
    public ApiResult<Void> handleOther(Exception e) {
        log.error("[unhandled]", e);
        return ApiResult.fail(10000, "服务器内部错误");
    }
}
