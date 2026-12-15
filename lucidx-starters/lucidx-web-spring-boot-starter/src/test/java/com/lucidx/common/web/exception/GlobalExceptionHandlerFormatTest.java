package com.lucidx.common.web.exception;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.web.filter.TraceIdFilter;
import com.lucidx.common.web.property.LxWebProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 异常响应体格式断言：前端只认 {@code code}，所以这四个字段一个都不能少、类型不能变。
 */
@DisplayName("全局异常响应体格式")
class GlobalExceptionHandlerFormatTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        LxWebProperties properties = new LxWebProperties();
        mockMvc = MockMvcBuilders.standaloneSetup(new DemoController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .addFilters(new TraceIdFilter(properties.getTrace()))
                .build();
    }

    @AfterEach
    void tearDown() {
        TraceContext.clear();
    }

    @Test
    @DisplayName("业务异常：HTTP 200 + 业务码 + 提示 + traceId")
    void businessExceptionShouldReturnRWithBusinessCode() throws Exception {
        mockMvc.perform(get("/demo/conflict"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Lx-Trace-Id"))
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()))
                .andExpect(jsonPath("$.msg").value("角色编码已存在"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("无权限：HTTP 403 + code 403")
    void forbiddenShouldReturn403() throws Exception {
        mockMvc.perform(get("/demo/forbidden"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("缺参数：HTTP 400 + code 1001")
    void missingParameterShouldReturnParamInvalid() throws Exception {
        mockMvc.perform(get("/demo/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()));
    }

    @Test
    @DisplayName("校验失败：HTTP 400 + 字段名出现在提示里")
    void validationFailureShouldMentionField() throws Exception {
        mockMvc.perform(post("/demo/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()))
                .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("name")));
    }

    @Test
    @DisplayName("未捕获异常：HTTP 500 + code 500，且不泄漏堆栈")
    void unexpectedExceptionShouldNotLeakStackTrace() throws Exception {
        mockMvc.perform(get("/demo/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ErrorCode.SYSTEM_ERROR.getCode()))
                .andExpect(jsonPath("$.msg").value(ErrorCode.SYSTEM_ERROR.getMessage()));
    }

    @Test
    @DisplayName("上游 traceId 透传：请求头进来，响应头与响应体都用同一个")
    void incomingTraceIdShouldBePropagated() throws Exception {
        mockMvc.perform(get("/demo/conflict").header("X-Lx-Trace-Id", "upstream-trace-001"))
                .andExpect(header().string("X-Lx-Trace-Id", "upstream-trace-001"))
                .andExpect(jsonPath("$.traceId").value("upstream-trace-001"));
    }

    @Test
    @DisplayName("请求结束后清理线程上下文，线程池复用不串 traceId")
    void shouldClearTraceContextAfterRequest() throws Exception {
        mockMvc.perform(get("/demo/conflict"));

        assertThat(TraceContext.get()).isNull();
    }

    @RestController
    static class DemoController {

        @GetMapping("/demo/conflict")
        String conflict() {
            throw new ServiceException(ErrorCode.CONFLICT, "角色编码已存在");
        }

        @GetMapping("/demo/forbidden")
        String forbidden() {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }

        @GetMapping("/demo/param")
        String param(@RequestParam("name") String name) {
            return name;
        }

        @GetMapping("/demo/boom")
        String boom() {
            throw new IllegalStateException("boom");
        }

        @PostMapping("/demo/validate")
        String validate(@Valid @RequestBody DemoCmd cmd) {
            return cmd.getName();
        }
    }

    static class DemoCmd {

        @NotBlank
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
