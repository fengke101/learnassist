package com.learnassist.support.llm.adapter;

import com.learnassist.common.exception.BizException;
import com.learnassist.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 调用厂商接口失败的异常。
 *
 * <p>带上 HTTP 状态码与厂商返回的错误摘要，方便前端区分
 * "Key 错了" / "余额不足" / "被限流" 三种最常见的情况。
 */
@Getter
public class LlmCallException extends BizException {

    private final int httpStatus;
    private final String upstreamMessage;

    public LlmCallException(int httpStatus, String upstreamMessage) {
        super(mapCode(httpStatus), buildMessage(httpStatus, upstreamMessage));
        this.httpStatus = httpStatus;
        this.upstreamMessage = upstreamMessage;
    }

    private static int mapCode(int http) {
        if (http == 401 || http == 403) {
            return ErrorCode.UPSTREAM_UNAUTHORIZED;
        }
        if (http == 402) {
            return ErrorCode.UPSTREAM_INSUFFICIENT_BALANCE;
        }
        if (http == 429) {
            return ErrorCode.UPSTREAM_RATE_LIMITED;
        }
        if (http >= 500) {
            return ErrorCode.UPSTREAM_TIMEOUT;
        }
        return ErrorCode.LLM_NOT_CONFIGURED;
    }

    private static String buildMessage(int http, String upstream) {
        String hint = switch (http) {
            case 401, 403 -> "API Key 无效或没有权限";
            case 402 -> "账户余额不足";
            case 429 -> "请求过于频繁，已被限流";
            default -> http >= 500 ? "厂商服务暂时不可用" : "厂商接口返回异常";
        };
        String detail = upstream == null || upstream.isBlank() ? "" : "（" + shorten(upstream) + "）";
        return hint + detail;
    }

    private static String shorten(String s) {
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() > 120 ? one.substring(0, 120) + "…" : one;
    }
}
