package com.lucidx.common.web.jackson;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.lucidx.common.web.property.LxWebProperties;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;

/**
 * 统一 JSON 序列化口径：
 * <ul>
 *   <li>未知字段不报错——前后端滚动发布时，旧服务不该因为新前端多传一个字段就 400</li>
 *   <li>时间输出 ISO-8601 而不是 epoch 数字</li>
 *   <li>{@code Long} 默认输出字符串，避免雪花 ID 在 JS 侧被精度截断</li>
 * </ul>
 */
public class LxJacksonCustomizer implements Jackson2ObjectMapperBuilderCustomizer {

    private final LxWebProperties.Jackson properties;

    public LxJacksonCustomizer(LxWebProperties.Jackson properties) {
        this.properties = properties;
    }

    @Override
    public void customize(Jackson2ObjectMapperBuilder builder) {
        builder.featuresToDisable(
                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE,
                SerializationFeature.WRITE_DATES_AS_TIMESTAMPS,
                SerializationFeature.WRITE_DATES_WITH_CONTEXT_TIME_ZONE);
        if (properties.isLongAsString()) {
            builder.serializerByType(Long.class, ToStringSerializer.instance);
            builder.serializerByType(Long.TYPE, ToStringSerializer.instance);
        }
        if (properties.isBigDecimalAsString()) {
            builder.serializerByType(BigDecimal.class, ToStringSerializer.instance);
        }
    }
}
