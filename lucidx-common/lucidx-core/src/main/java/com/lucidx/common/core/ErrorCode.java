package com.lucidx.common.core;

/**
 * 全平台错误码。
 *
 * <p>错误码分段约定：{@code 0} 成功；{@code 1xxx} 通用；{@code 11xx} 租户与权限；{@code 401/403/500}
 * 沿用 HTTP 语义，方便网关与前端按状态码分流。</p>
 */
public enum ErrorCode {

    SUCCESS(0, "成功"),

    PARAM_INVALID(1001, "参数校验失败"),
    NOT_FOUND(1002, "资源不存在"),
    CONFLICT(1003, "数据冲突"),
    OPERATION_REJECTED(1004, "操作被拒绝"),
    REMOTE_CALL_FAILED(1005, "远程调用失败"),

    TENANT_REQUIRED(1101, "缺少租户上下文"),
    TENANT_DISABLED(1102, "租户已停用或已到期"),
    SESSION_VERSION_MISMATCH(1103, "权限已变更，请重新登录"),
    CROSS_TENANT_DENIED(1104, "不允许跨租户执行写操作"),
    TENANT_QUOTA_EXCEEDED(1105, "租户配额已用尽"),

    UNAUTHORIZED(401, "未认证或凭证已失效"),
    FORBIDDEN(403, "无访问权限"),

    SYSTEM_ERROR(500, "系统内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
