package com.lucidx.common.core;

import java.io.Serializable;

/**
 * 统一响应体。
 *
 * <p>约定：{@code code == 0} 表示成功，其余为失败；HTTP 状态码仍由传输层决定，
 * 前端拦截器以此处的 {@code code} 为唯一判据，页面不再写 {@code if (res.code === 200)}。</p>
 *
 * @param code    业务码，{@code 0} 表示成功
 * @param msg     提示信息，失败时必填
 * @param data    业务数据
 * @param traceId 链路 ID，由 web starter 的 TraceIdFilter 回填
 * @param <T>     业务数据类型
 */
public record R<T>(int code, String msg, T data, String traceId) implements Serializable {

    private static final long serialVersionUID = 1L;

    public R {
        if (msg == null) {
            msg = "";
        }
    }

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> ok(T data) {
        return new R<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data, null);
    }

    public static <T> R<T> fail(ErrorCode errorCode) {
        return fail(errorCode.getCode(), errorCode.getMessage());
    }

    public static <T> R<T> fail(ErrorCode errorCode, String msg) {
        return fail(errorCode.getCode(), msg);
    }

    public static <T> R<T> fail(int code, String msg) {
        return new R<>(code, msg, null, null);
    }

    public static <T> R<T> fail(ServiceException e) {
        return fail(e.getCode(), e.getMessage());
    }

    /**
     * 回填 traceId，便于前端报错时直接携带链路 ID 反馈问题。
     */
    public R<T> withTraceId(String traceId) {
        return new R<>(code, msg, data, traceId);
    }

    public boolean isSuccess() {
        return code == ErrorCode.SUCCESS.getCode();
    }
}
