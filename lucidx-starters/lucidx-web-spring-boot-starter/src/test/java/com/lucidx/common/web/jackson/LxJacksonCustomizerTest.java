package com.lucidx.common.web.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.web.property.LxWebProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Jackson 序列化口径")
class LxJacksonCustomizerTest {

    @Test
    @DisplayName("默认把 Long 输出为字符串，避免雪花 ID 在 JS 侧精度截断")
    void longShouldBeSerializedAsStringByDefault() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());

        String json = mapper.writeValueAsString(new Payload(1_234_567_890_123_456_789L));

        assertThat(json).isEqualTo("{\"id\":\"1234567890123456789\"}");
    }

    @Test
    @DisplayName("关闭 longAsString 后恢复数字输出")
    void longShouldBeSerializedAsNumberWhenDisabled() throws Exception {
        LxWebProperties.Jackson properties = new LxWebProperties.Jackson();
        properties.setLongAsString(false);
        ObjectMapper mapper = buildMapper(properties);

        String json = mapper.writeValueAsString(new Payload(42L));

        assertThat(json).isEqualTo("{\"id\":42}");
    }

    @Test
    @DisplayName("未知字段不报错，保证前后端滚动发布兼容")
    void unknownPropertyShouldNotFail() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());

        Payload payload = mapper.readValue("{\"id\":\"1\",\"notExist\":true}", Payload.class);

        assertThat(payload.getId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("精确十进制保留小数位并以字符串输出")
    void decimalShouldKeepPrecisionAndScale() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());
        BigDecimal amount = new BigDecimal("9007199254740993.0100");

        assertThat(mapper.writeValueAsString(Map.of("amount", amount)))
                .isEqualTo("{\"amount\":\"9007199254740993.0100\"}");
        BigDecimal restored = mapper.readValue(mapper.writeValueAsString(amount), BigDecimal.class);
        assertThat(restored).isEqualTo(amount);
    }

    @Test
    @DisplayName("关闭十进制字符串开关后保留旧数字响应，Long 开关不受影响")
    void decimalSwitchShouldBeIndependent() throws Exception {
        LxWebProperties.Jackson properties = new LxWebProperties.Jackson();
        properties.setBigDecimalAsString(false);
        ObjectMapper mapper = buildMapper(properties);

        assertThat(mapper.writeValueAsString(new BigDecimal("12.0100"))).isEqualTo("12.0100");
        assertThat(mapper.writeValueAsString(42L)).isEqualTo("\"42\"");
    }

    @Test
    @DisplayName("数组中的负数和指数形式也保持精确十进制字符串")
    void decimalsInCollectionsShouldStayExact() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());

        assertThat(mapper.writeValueAsString(List.of(new BigDecimal("-0.0100"), new BigDecimal("1E+100"))))
                .isEqualTo("[\"-0.0100\",\"1E+100\"]");
    }

    @Test
    @DisplayName("旧客户端的数字十进制请求仍可精确反序列化")
    void numericDecimalRequestsShouldRemainCompatible() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());

        assertThat(mapper.readValue("9007199254740993.0100", BigDecimal.class))
                .isEqualTo(new BigDecimal("9007199254740993.0100"));
    }

    @Test
    @DisplayName("日期输入输出不被上下文时区悄悄转换")
    void offsetDateTimeShouldKeepItsOffset() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());
        mapper.setTimeZone(TimeZone.getTimeZone("UTC"));
        String json = "\"2026-12-17T10:15:30.123456+08:00\"";

        OffsetDateTime restored = mapper.readValue(json, OffsetDateTime.class);
        assertThat(restored).isEqualTo(OffsetDateTime.parse("2026-12-17T10:15:30.123456+08:00"));
        assertThat(mapper.writeValueAsString(restored)).isEqualTo(json);
    }

    @Test
    @DisplayName("Instant 输出 ISO-8601 字符串且不丢失纳秒")
    void instantShouldRoundTripAsIsoString() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());
        Instant instant = Instant.parse("2026-12-17T02:15:30.123456789Z");

        String json = mapper.writeValueAsString(instant);
        assertThat(json).isEqualTo("\"2026-12-17T02:15:30.123456789Z\"");
        assertThat(mapper.readValue(json, Instant.class)).isEqualTo(instant);
    }

    @Test
    @DisplayName("普通整数和浮点响应不会被十进制契约改成字符串")
    void ordinaryNumbersShouldNotChange() throws Exception {
        ObjectMapper mapper = buildMapper(new LxWebProperties.Jackson());

        assertThat(mapper.writeValueAsString(7)).isEqualTo("7");
        assertThat(mapper.writeValueAsString(1.25d)).isEqualTo("1.25");
    }

    private ObjectMapper buildMapper(LxWebProperties.Jackson properties) {
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        new LxJacksonCustomizer(properties).customize(builder);
        return builder.build();
    }

    static class Payload {

        private Long id;

        Payload() {
        }

        Payload(Long id) {
            this.id = id;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }
    }
}
