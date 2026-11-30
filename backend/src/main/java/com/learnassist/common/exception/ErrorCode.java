package com.learnassist.common.exception;

/**
 * 错误码分段约定，与前端 api/error.ts 保持一致。
 * <pre>
 *   10000-19999  通用
 *   20000-29999  认证授权
 *   30000-39999  业务
 *   40000-49999  外部依赖（大模型服务等）
 * </pre>
 */
public final class ErrorCode {

    private ErrorCode() {
    }

    public static final int PARAM_INVALID = 10001;
    public static final int NOT_FOUND = 10002;

    public static final int UNAUTHORIZED = 20001;
    public static final int TOKEN_EXPIRED = 20002;
    public static final int FORBIDDEN = 20003;

    public static final int LLM_NOT_CONFIGURED = 30001;
    public static final int DOC_PARSE_FAILED = 30002;
    public static final int INDEX_NOT_READY = 30003;

    public static final int UPSTREAM_TIMEOUT = 40001;
    public static final int UPSTREAM_UNAUTHORIZED = 40002;
    public static final int UPSTREAM_INSUFFICIENT_BALANCE = 40003;
    public static final int UPSTREAM_RATE_LIMITED = 40004;
}
