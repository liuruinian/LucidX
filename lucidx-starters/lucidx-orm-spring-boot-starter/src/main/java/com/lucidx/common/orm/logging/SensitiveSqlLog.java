package com.lucidx.common.orm.logging;

import com.lucidx.common.permission.SensitiveLogSanitizer;
import org.apache.ibatis.logging.Log;
import org.apache.ibatis.logging.slf4j.Slf4jImpl;

/**
 * 参数及结果行可能包含受保护原文，SQL 日志不继承操作者的字段读取权限。
 */
public final class SensitiveSqlLog implements Log {
	private final Log delegate;

	public SensitiveSqlLog(String name) {
		this.delegate = new Slf4jImpl(name);
	}

	@Override
	public boolean isDebugEnabled() {
		return this.delegate.isDebugEnabled();
	}

	@Override
	public boolean isTraceEnabled() {
		return this.delegate.isTraceEnabled();
	}

	@Override
	public void error(String message, Throwable error) {
		this.delegate.error(SensitiveLogSanitizer.message(message) + "\n" + SensitiveLogSanitizer
				.exceptionSummary(error));
	}

	@Override
	public void error(String message) {
		this.delegate.error(SensitiveLogSanitizer.message(message));
	}

	@Override
	public void debug(String message) {
		this.delegate.debug(protect(message));
	}

	@Override
	public void trace(String message) {
		this.delegate.trace(protect(message));
	}

	@Override
	public void warn(String message) {
		this.delegate.warn(SensitiveLogSanitizer.message(message));
	}

	private String protect(String message) {
		if (message != null && (message.contains("Parameters:") || message.contains("Row:"))) {
			return "SQL 参数或结果行 " + SensitiveLogSanitizer.HIDDEN;
		}
		return SensitiveLogSanitizer.message(message);
	}
}
