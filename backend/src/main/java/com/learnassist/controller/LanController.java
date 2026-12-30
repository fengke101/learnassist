package com.learnassist.controller;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.common.result.ApiResult;
import com.learnassist.model.vo.AuthResultVO;
import com.learnassist.support.lan.LanAccessService;
import com.learnassist.support.lan.LanAccessUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 掌上服务：电脑端开启服务生成配对码，手机扫码/输入配对码后获得设备令牌。
 * 管理类接口仅限本机回环访问；配对接口由配对码鉴权。
 */
@Tag(name = "掌上服务", description = "电脑端掌上服务开关、配对与设备管理")
@RestController
@RequestMapping("/api/lan")
@RequiredArgsConstructor
public class LanController {

    private final LanAccessService lanAccessService;

    public record StartRequest(List<String> addresses) {
    }

    public record PairRequest(String code, String deviceName) {
    }

    @Operation(summary = "掌上服务状态")
    @GetMapping("/status")
    public ApiResult<Map<String, Object>> status(HttpServletRequest request) {
        requireLoopback(request);
        return ApiResult.ok(lanAccessService.status());
    }

    @Operation(summary = "开启掌上服务并生成配对码")
    @PostMapping("/start")
    public ApiResult<Map<String, Object>> start(@RequestBody(required = false) StartRequest body,
                                                HttpServletRequest request) {
        requireLoopback(request);
        return ApiResult.ok(lanAccessService.start(body == null ? null : body.addresses()));
    }

    @Operation(summary = "刷新配对二维码")
    @PostMapping("/refresh")
    public ApiResult<Map<String, Object>> refresh(HttpServletRequest request) {
        requireLoopback(request);
        return ApiResult.ok(lanAccessService.refreshCode());
    }

    @Operation(summary = "关闭掌上服务并断开全部设备")
    @PostMapping("/stop")
    public ApiResult<Map<String, Object>> stop(HttpServletRequest request) {
        requireLoopback(request);
        return ApiResult.ok(lanAccessService.stop());
    }

    @Operation(summary = "断开指定设备")
    @PostMapping("/devices/{id}/revoke")
    public ApiResult<Map<String, Object>> revoke(@PathVariable String id, HttpServletRequest request) {
        requireLoopback(request);
        return ApiResult.ok(lanAccessService.revoke(id));
    }

    @Operation(summary = "手机配对（配对码换设备令牌）")
    @PostMapping("/pair")
    public ApiResult<AuthResultVO> pair(@RequestBody PairRequest body, HttpServletRequest request) {
        String clientIp = LanAccessUtil.resolveClientIp(request);
        String userAgent = request.getHeader("User-Agent");
        return ApiResult.ok(lanAccessService.pair(
                body == null ? null : body.code(),
                body == null ? null : body.deviceName(),
                clientIp,
                userAgent));
    }

    private void requireLoopback(HttpServletRequest request) {
        if (!LanAccessUtil.isLoopbackRequest(request)) {
            throw new BizException(ErrorCode.FORBIDDEN, "该操作仅限本机使用");
        }
    }
}
