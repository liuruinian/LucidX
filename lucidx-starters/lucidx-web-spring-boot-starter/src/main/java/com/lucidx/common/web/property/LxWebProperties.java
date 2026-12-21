package com.lucidx.common.web.property;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import com.lucidx.common.core.constant.LxConstants;
import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * web starter 配置项，前缀 {@code lucidx.web}。
 *
 * <p>默认值一律写在字段上，不在 yaml 里给——否则 Nacos 刷新会把代码兜底覆盖成空值。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.web")
public class LxWebProperties {

	@Valid
	private final Trace trace = new Trace();
	@Valid
	private final Xss xss = new Xss();
	private final Jackson jackson = new Jackson();
	/**
	 * 总开关，关闭后本 starter 不装配任何 Bean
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

	public Xss getXss() {
		return this.xss;
	}

	public Jackson getJackson() {
		return this.jackson;
	}

	/**
	 * traceId 透传相关配置。
	 */
	public static class Trace {

		/**
		 * 是否启用 TraceIdFilter
		 */
		private boolean enabled = true;

		/**
		 * 透传用的请求头 / 响应头名
		 */
		@NotBlank
		private String header = LxConstants.HEADER_TRACE_ID;

		public boolean isEnabled() {
			return this.enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public String getHeader() {
			return this.header;
		}

		public void setHeader(String header) {
			this.header = header;
		}
	}

	/**
	 * XSS 过滤相关配置。
	 *
	 * <p>默认只处理查询参数与表单参数，不改请求体——JSON 接口的防 XSS 责任在「输出编码」，
	 * 在入口转义会把 {@code <} 之类的合法数据写坏，存进库里再也回不去了。</p>
	 */
	public static class Xss {

		/**
		 * 是否启用 XssFilter
		 */
		private boolean enabled = true;

		/**
		 * 跳过的路径（Ant 风格），常用于文件上传、富文本接口
		 */
		private List<@NotBlank String> ignoreUrls = List.of("/actuator/**");

		public boolean isEnabled() {
			return this.enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public List<String> getIgnoreUrls() {
			return this.ignoreUrls;
		}

		public void setIgnoreUrls(@Nullable List<String> ignoreUrls) {
			this.ignoreUrls = ignoreUrls == null ? List.of() : List.copyOf(ignoreUrls);
		}
	}

	/**
	 * Jackson 序列化相关配置。
	 */
	public static class Jackson {

		/**
		 * 是否把 {@code Long} / {@code long} 序列化为字符串。
		 *
		 * <p>默认开启：雪花 ID 是 19 位，超过 JS {@code Number.MAX_SAFE_INTEGER}（2^53），
		 * 直接给数字会让前端在无提示的情况下把 ID 改错一位，后续按错误 ID 删除数据。</p>
		 */
		private boolean longAsString = true;

		/**
		 * 精确十进制默认输出字符串，避免金额经过 JS Number 时丢失精度。
		 */
		private boolean bigDecimalAsString = true;

		public boolean isLongAsString() {
			return this.longAsString;
		}

		public void setLongAsString(boolean longAsString) {
			this.longAsString = longAsString;
		}

		public boolean isBigDecimalAsString() {
			return this.bigDecimalAsString;
		}

		public void setBigDecimalAsString(boolean bigDecimalAsString) {
			this.bigDecimalAsString = bigDecimalAsString;
		}
	}
}
