package com.lucidx.common.web.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.web.property.LxWebProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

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
