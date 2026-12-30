package com.learnassist.support.lan;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 掌上服务来源判定：识别本机回环与经本机隧道转发的真实来源。
 */
public final class LanAccessUtil {

    private LanAccessUtil() {
    }

    public static boolean isLoopback(String ip) {
        if (ip == null) {
            return false;
        }
        String s = ip.trim();
        return "127.0.0.1".equals(s)
                || "::1".equals(s)
                || "0:0:0:0:0:0:0:1".equals(s)
                || "::ffff:127.0.0.1".equals(s)
                || s.startsWith("127.");
    }

    /**
     * 直连地址不是回环时直接采用它（局域网直连）；直连是回环时才参考转发头，
     * 用于 cloudflared 等在本机反向代理的场景，避免外网流量被误判成本机请求。
     */
    public static String resolveClientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!isLoopback(remote)) {
            return remote;
        }
        // 本机回环直连但携带代理头：按外部请求处理（即便头里写的是回环地址），
        // 防止经隧道/反向代理转发的公网请求被误判成本机请求。
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return isLoopback(cf.trim()) ? "forwarded:loopback" : cf.trim();
        }
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            return (first.isEmpty() || isLoopback(first)) ? "forwarded:loopback" : first;
        }
        String xr = request.getHeader("X-Real-IP");
        if (xr != null && !xr.isBlank()) {
            return isLoopback(xr.trim()) ? "forwarded:loopback" : xr.trim();
        }
        String fwd = request.getHeader("Forwarded");
        if (fwd != null && !fwd.isBlank()) {
            return "forwarded";
        }
        return remote;
    }

    public static boolean isLoopbackRequest(HttpServletRequest request) {
        return isLoopback(resolveClientIp(request));
    }
}
