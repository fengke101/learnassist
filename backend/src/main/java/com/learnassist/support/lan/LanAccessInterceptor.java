package com.learnassist.support.lan;

import com.learnassist.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 掌上服务访问控制。
 *
 * <p>本机回环请求不受影响；来自局域网/公网通道的请求：
 * <ul>
 *   <li>掌上服务未开启时，除 /api/health 外一律拒绝；</li>
 *   <li>开启后只有 /api/health、/api/lan/pair 可在未配对时访问；</li>
 *   <li>其余接口必须携带已配对设备的 la-token。</li>
 * </ul>
 * 覆盖接口文档路径，避免通过文档页面暴露或调用接口。
 */
@Component
@RequiredArgsConstructor
public class LanAccessInterceptor implements HandlerInterceptor {

    private final LanAccessService lanAccessService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        String clientIp = LanAccessUtil.resolveClientIp(request);
        if (LanAccessUtil.isLoopback(clientIp)) {
            return true;
        }
        // 健康检查无敏感信息，允许任何来源探测是否可达
        if ("/api/health".equals(path)) {
            return true;
        }
        if (!lanAccessService.isEnabled()) {
            return deny(response, "电脑端未开启掌上服务");
        }
        if ("/api/lan/pair".equals(path)) {
            return true;
        }
        String token = request.getHeader("la-token");
        if (token == null || token.isBlank() || !lanAccessService.isDeviceToken(token)) {
            return deny(response, "设备未配对或连接已失效，请在电脑端重新扫码");
        }
        lanAccessService.touch(token);
        return true;
    }

    private boolean deny(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":" + ErrorCode.FORBIDDEN + ",\"message\":\"" + message + "\",\"data\":null,\"traceId\":null}");
        return false;
    }
}
