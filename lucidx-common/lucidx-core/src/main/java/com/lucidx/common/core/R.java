package com.lucidx.common.core;

import java.io.Serializable;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * 统一响应体。
 *
 * <p>约定：{@code code == 0} 表示成功，其余为失败；HTTP 状态码仍由传输层决定，
 * 前端拦截器以此处的 {@code code} 为唯一判据，页面不再写 {@code if (res.code === 200)}。</p>
 *
 * @param code    业务码，{@code 0} 表示成功
 * @param msg     提示信息，失败时必填
 * @param data    业务数据。无返回值或失败时为空
 * @param traceId 链路 ID，尚未由 TraceIdFilter 回填时为空
 * @param <T>     业务数据类型
 */
@NullMarked
public record R<T>(int code, String msg, @Nullable T data, @Nullable String traceId) implements Serializable {

	private static final long serialVersionUID = 1L;

	public R(int code, @Nullable String msg, @Nullable T data, @Nullable String traceId) {
		this.code = code;
		this.msg = msg == null ? "" : msg;
		this.data = data;
		this.traceId = traceId;
	}

	public static <T> R<T> ok() {
		return ok(null);
	}

	public static <T> R<T> ok(@Nullable T data) {
		return new R<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data, null);
	}

	public static <T> R<T> fail(ErrorCode errorCode) {
		return fail(errorCode.getCode(), errorCode.getMessage());
	}

	public static <T> R<T> fail(ErrorCode errorCode, @Nullable String msg) {
		return fail(errorCode.getCode(), msg);
	}

	public static <T> R<T> fail(int code, @Nullable String msg) {
		return new R<>(code, msg, null, null);
	}

	public static <T> R<T> fail(ServiceException failure) {
		return fail(failure.getCode(), failure.getMessage());
	}

	/**
	 * 回填 traceId，便于前端报错时直接携带链路 ID 反馈问题。
	 */
	public R<T> withTraceId(@Nullable String traceId) {
		return new R<>(this.code, this.msg, this.data, traceId);
	}

	public boolean isSuccess() {
		return this.code == ErrorCode.SUCCESS.getCode();
	}

	@Override
	public String toString() {
		return "R[code=" + this.code + "]";
	}
}
