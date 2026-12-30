package com.learnassist.support.lan;

import cn.dev33.satoken.stp.StpUtil;
import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import com.learnassist.model.vo.AuthResultVO;
import com.learnassist.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 掌上服务：电脑端开启后生成一次性配对码，手机在局域网/公网通道上用配对码换取设备令牌。
 * 状态仅保存在内存，关闭电脑端或重启后端后自动失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LanAccessService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long CODE_TTL_MS = 5 * 60 * 1000L;
    private static final long DEVICE_TOKEN_TIMEOUT_SECONDS = 7L * 24 * 3600;
    private static final int MAX_FAILED_PAIR_ATTEMPTS = 10;

    private final AuthService authService;

    private boolean enabled = false;
    private String code;
    private long codeExpiresAt = 0;
    private List<String> addresses = List.of();
    private int failedPairAttempts = 0;
    private final Map<String, LanDevice> devicesByToken = new ConcurrentHashMap<>();
    private final Map<String, LanDevice> devicesById = new ConcurrentHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isDeviceToken(String token) {
        return token != null && devicesByToken.containsKey(token);
    }

    public void touch(String token) {
        LanDevice d = token == null ? null : devicesByToken.get(token);
        if (d != null) {
            d.lastSeenAt = System.currentTimeMillis();
        }
    }

    public synchronized Map<String, Object> start(List<String> requestedAddresses) {
        if (!enabled) {
            logoutAllDevices();
            enabled = true;
        }
        if (requestedAddresses != null) {
            List<String> cleaned = new ArrayList<>();
            for (String a : requestedAddresses) {
                if (a == null) {
                    continue;
                }
                String t = a.trim();
                if ((t.startsWith("http://") || t.startsWith("https://"))
                        && !t.contains(" ") && !cleaned.contains(t)) {
                    cleaned.add(t);
                }
                if (cleaned.size() >= 8) {
                    break;
                }
            }
            if (!cleaned.isEmpty()) {
                addresses = List.copyOf(cleaned);
            }
        }
        issueCode();
        log.info("掌上服务已开启，候选地址 {} 个", addresses.size());
        return status();
    }

    public synchronized Map<String, Object> refreshCode() {
        if (!enabled) {
            throw new BizException(ErrorCode.PARAM_INVALID, "掌上服务尚未开启");
        }
        issueCode();
        return status();
    }

    public synchronized Map<String, Object> stop() {
        enabled = false;
        code = null;
        codeExpiresAt = 0;
        failedPairAttempts = 0;
        logoutAllDevices();
        log.info("掌上服务已关闭");
        return status();
    }

    public synchronized Map<String, Object> revoke(String deviceId) {
        LanDevice d = deviceId == null ? null : devicesById.remove(deviceId);
        if (d != null) {
            devicesByToken.remove(d.token, d);
            try {
                StpUtil.logoutByTokenValue(d.token);
            } catch (Exception e) {
                log.warn("注销掌上设备会话失败: {}", e.getMessage());
            }
            log.info("掌上设备已断开: id={} name={}", d.id, d.name);
        }
        return status();
    }

    /**
     * 手机配对：校验一次性配对码后复用本地用户的登录会话，生成独立设备令牌。
     * 配对码成功使用一次后立即失效；连续输错达到上限需要电脑端刷新二维码。
     */
    public AuthResultVO pair(String pairCode, String deviceName, String clientIp, String userAgent) {
        synchronized (this) {
            if (!enabled) {
                throw new BizException(ErrorCode.FORBIDDEN, "电脑端未开启掌上服务");
            }
            if (code == null || System.currentTimeMillis() > codeExpiresAt) {
                code = null;
                codeExpiresAt = 0;
                throw new BizException(ErrorCode.FORBIDDEN, "二维码已过期，请在电脑端刷新二维码");
            }
            if (failedPairAttempts >= MAX_FAILED_PAIR_ATTEMPTS) {
                throw new BizException(ErrorCode.FORBIDDEN, "配对尝试次数过多，请在电脑端刷新二维码");
            }
            String submitted = pairCode == null ? "" : pairCode.trim();
            if (!code.equalsIgnoreCase(submitted)) {
                failedPairAttempts++;
                throw new BizException(ErrorCode.FORBIDDEN, "配对码不正确");
            }
            // 配对码单次使用，避免二维码被同网络内其他人复用
            code = null;
            codeExpiresAt = 0;
            failedPairAttempts = 0;
        }

        AuthResultVO result = authService.localLogin();
        try {
            StpUtil.renewTimeout(DEVICE_TOKEN_TIMEOUT_SECONDS);
        } catch (Exception e) {
            log.warn("延长掌上设备会话有效期失败: {}", e.getMessage());
        }
        result.setExpiresIn((int) DEVICE_TOKEN_TIMEOUT_SECONDS);

        String token = result.getAccessToken();
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String name = (deviceName == null || deviceName.isBlank()) ? "手机" : deviceName.trim();
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        LanDevice device = new LanDevice(id, token, name, clientIp, userAgent, System.currentTimeMillis());
        devicesByToken.put(token, device);
        devicesById.put(id, device);
        log.info("掌上设备已配对: id={} name={} ip={}", id, name, clientIp);
        return result;
    }

    public synchronized Map<String, Object> status() {
        if (code != null && System.currentTimeMillis() > codeExpiresAt) {
            code = null;
            codeExpiresAt = 0;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("code", enabled ? code : null);
        m.put("codeExpiresAt", enabled ? codeExpiresAt : 0);
        m.put("addresses", addresses);
        List<Map<String, Object>> list = new ArrayList<>();
        for (LanDevice d : devicesById.values()) {
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", d.id);
            v.put("name", d.name);
            v.put("ip", d.ip);
            v.put("pairedAt", d.pairedAt);
            v.put("lastSeenAt", d.lastSeenAt);
            list.add(v);
        }
        m.put("devices", list);
        return m;
    }

    private void issueCode() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        code = sb.toString();
        codeExpiresAt = System.currentTimeMillis() + CODE_TTL_MS;
        failedPairAttempts = 0;
    }

    private void logoutAllDevices() {
        for (LanDevice d : devicesByToken.values()) {
            try {
                StpUtil.logoutByTokenValue(d.token);
            } catch (Exception e) {
                log.warn("注销掌上设备会话失败: {}", e.getMessage());
            }
        }
        devicesByToken.clear();
        devicesById.clear();
    }

    public static class LanDevice {
        public final String id;
        public final String token;
        public final String name;
        public final String ip;
        public final String userAgent;
        public final long pairedAt;
        public volatile long lastSeenAt;

        LanDevice(String id, String token, String name, String ip, String userAgent, long pairedAt) {
            this.id = id;
            this.token = token;
            this.name = name;
            this.ip = ip;
            this.userAgent = userAgent;
            this.pairedAt = pairedAt;
            this.lastSeenAt = pairedAt;
        }
    }
}
