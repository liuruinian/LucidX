package com.lucidx.common.web.jackson;

import java.math.BigDecimal;

import com.lucidx.common.web.property.LxWebProperties;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * 统一 JSON 序列化口径：
 * <ul>
 *   <li>未知字段不报错——前后端滚动发布时，旧服务不该因为新前端多传一个字段就 400</li>
 *   <li>时间输出 ISO-8601 而不是 epoch 数字</li>
 *   <li>{@code Long} 默认输出字符串，避免雪花 ID 在 JS 侧被精度截断</li>
 * </ul>
 */
public class LxJacksonCustomizer {

	private final LxWebProperties.Jackson properties;

	public LxJacksonCustomizer(LxWebProperties.Jackson properties) {
		this.properties = properties;
	}

	public void customize(JsonMapper.Builder builder) {
		builder.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
		builder.disable(DateTimeFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);
		builder.disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS,
			DateTimeFeature.WRITE_DATES_WITH_CONTEXT_TIME_ZONE);
		SimpleModule module = new SimpleModule("lucidx-json-format");
		if (this.properties.isLongAsString()) {
			module.addSerializer(Long.class, ToStringSerializer.instance)
				.addSerializer(Long.TYPE, ToStringSerializer.instance);
		}
		if (this.properties.isBigDecimalAsString()) {
			module.addSerializer(BigDecimal.class, ToStringSerializer.instance);
		}
		if (this.properties.isLongAsString() || this.properties.isBigDecimalAsString()) {
			builder.addModule(module);
		}
	}
}
