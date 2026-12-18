package com.lucidx.common.web.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.R;
import com.lucidx.common.web.autoconfigure.LxWebAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("真实 Jackson 自动装配与 HTTP 类型往返")
class LxJsonHttpContractTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, LxWebAutoConfiguration.class))
        .withPropertyValues("spring.jackson.time-zone=UTC");

    @Test
    @DisplayName("字符串主键、精确金额和时区通过 HTTP 往返保持完整")
    void stringsAndTimesShouldRoundTripThroughHttp() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            ContractController controller = new ContractController();
            MockMvc mvc = mvc(context.getBean(ObjectMapper.class), controller);

            mvc.perform(post("/contract").contentType(MediaType.APPLICATION_JSON).content("""
                    {
                      "id": "1234567890123456789",
                      "sequence": "1234567890123456788",
                      "amount": "9007199254740993.0100",
                      "occurredAt": "2026-12-17T10:15:30.123456+08:00",
                      "createdAt": "2026-12-17T02:15:30.123456789Z"
                    }
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value("1234567890123456789"))
                .andExpect(jsonPath("$.data.sequence").value("1234567890123456788"))
                .andExpect(jsonPath("$.data.amount").value("9007199254740993.0100"))
                .andExpect(jsonPath("$.data.occurredAt").value("2026-12-17T10:15:30.123456+08:00"))
                .andExpect(jsonPath("$.data.createdAt").value("2026-12-17T02:15:30.123456789Z"));

            assertThat(controller.received.amount()).isEqualTo(new BigDecimal("9007199254740993.0100"));
            assertThat(controller.received.id()).isEqualTo(1_234_567_890_123_456_789L);
            assertThat(controller.received.occurredAt()).isEqualTo(
                OffsetDateTime.parse("2026-12-17T10:15:30.123456+08:00"));
        });
    }

    @Test
    @DisplayName("旧数字请求仍兼容，响应升级为精确字符串")
    void legacyNumbersShouldRemainAccepted() {
        runner.run(context -> {
            MockMvc mvc = mvc(context.getBean(ObjectMapper.class), new ContractController());
            mvc.perform(post("/contract").contentType(MediaType.APPLICATION_JSON).content("""
                    {"id":1234567890123456789,"sequence":42,"amount":9007199254740993.0100}
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("1234567890123456789"))
                .andExpect(jsonPath("$.data.sequence").value("42"))
                .andExpect(jsonPath("$.data.amount").value("9007199254740993.0100"));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-17T10:15:30+05:45", "2026-12-17T10:15:30-03:30"})
    @DisplayName("非整小时时区不被 UTC 上下文归一化")
    void unusualOffsetsShouldStayUnchanged(String time) {
        runner.run(context -> {
            MockMvc mvc = mvc(context.getBean(ObjectMapper.class), new ContractController());
            mvc.perform(post("/contract").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"1\",\"amount\":\"1.00\",\"occurredAt\":\"" + time + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.occurredAt").value(time));
        });
    }

    @Test
    @DisplayName("配置绑定可关闭十进制字符串响应，不关闭 Long 契约")
    void decimalCompatibilitySwitchShouldBindThroughAutoConfiguration() {
        runner.withPropertyValues("lucidx.web.jackson.big-decimal-as-string=false").run(context -> {
            MockMvc mvc = mvc(context.getBean(ObjectMapper.class), new ContractController());
            mvc.perform(post("/contract").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"42\",\"amount\":\"12.0100\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("42"))
                .andExpect(jsonPath("$.data.amount").isNumber());
        });
    }

    @Test
    @DisplayName("非法十进制请求返回 400，不进入业务处理")
    void invalidDecimalShouldBeRejected() {
        runner.run(context -> {
            ContractController controller = new ContractController();
            MockMvc mvc = mvc(context.getBean(ObjectMapper.class), controller);
            mvc.perform(post("/contract").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"id\":\"1\",\"amount\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
            assertThat(controller.received).isNull();
        });
    }

    private MockMvc mvc(ObjectMapper mapper, ContractController controller) {
        return MockMvcBuilders.standaloneSetup(controller)
            .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
            .build();
    }

    record ContractPayload(Long id, long sequence, BigDecimal amount, OffsetDateTime occurredAt, Instant createdAt) {
    }

    @RestController
    static class ContractController {
        private ContractPayload received;

        @PostMapping("/contract")
        public R<ContractPayload> echo(@RequestBody ContractPayload payload) {
            received = payload;
            return R.ok(payload);
        }
    }
}
