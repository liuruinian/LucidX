package com.lucidx.common.logging.property;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 日志 starter 配置，前缀 {@code lucidx.logging}。
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.logging")
public class LxLoggingProperties {

	@Valid
	private final Logbook logbook = new Logbook();

	private final Trace trace = new Trace();

	/**
	 * 总开关
	 */
	private boolean enabled = true;

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Trace getTrace() {
		return this.trace;
	}

	public Logbook getLogbook() {
		return this.logbook;
	}

	/**
	 * Logbook 出入参日志配置。
	 */
	public static class Logbook {

		/**
		 * 是否启用 Logbook
		 */
		private boolean enabled = true;

		/**
		 * 是否记录请求/响应体；默认关闭——登录、改密接口的 body 是明文口令
		 */
		private boolean includeBody = false;

		/**
		 * 不记录日志的路径（Ant 风格）：健康检查、探活、接口文档
		 */
		private List<@NotBlank String> excludePaths = List.of(
			"/actuator/**",
			"/v3/api-docs/**",
			"/swagger-ui/**",
			"/favicon.ico");

		public boolean isEnabled() {
			return this.enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public boolean isIncludeBody() {
			return this.includeBody;
		}

		public void setIncludeBody(boolean includeBody) {
			this.includeBody = includeBody;
		}

		public List<String> getExcludePaths() {
			return this.excludePaths;
		}

		public void setExcludePaths(@Nullable List<String> excludePaths) {
			this.excludePaths = excludePaths == null ? List.of() : List.copyOf(excludePaths);
		}
	}

	public static class Trace {
		private boolean acceptTraceparent;

		public boolean isAcceptTraceparent() {
			return this.acceptTraceparent;
		}

		public void setAcceptTraceparent(boolean acceptTraceparent) {
			this.acceptTraceparent = acceptTraceparent;
		}
	}
}
