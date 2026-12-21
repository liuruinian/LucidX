package com.lucidx.common.web.exception;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;

import com.lucidx.common.core.ErrorCode;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MultipartErrorTest {
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Upload())
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    @Test
    void oversizedRequestsAreRejectedBeforeTheServiceWithAnExplicitSizeError() throws Exception {
        mvc.perform(multipart("/too-large"))
            .andExpect(status().is(413))
            .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()))
            .andExpect(jsonPath("$.msg").value(containsString("大小")));
    }

    @Test
    void malformedRequestsAndMissingPartsDoNotRevealInternalPaths() throws Exception {
        for (String path : new String[]{"/missing", "/malformed"}) {
            mvc.perform(multipart(path))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()))
                .andExpect(jsonPath("$.msg").value(not(containsString("private"))));
        }
    }

    @Test
    void missingIdempotencyKeyIsAClientError() throws Exception {
        mvc.perform(multipart("/provision"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(ErrorCode.PARAM_INVALID.getCode()));
    }

    @RestController
    static class Upload {
        @PostMapping("/provision")
        void provision(@RequestHeader("Idempotency-Key") String id) {
            throw new AssertionError("没有幂等键不得开通");
        }

        @PostMapping("/missing")
        void missing(@RequestParam("file") MultipartFile file) {
            throw new AssertionError("不应调用控制器");
        }

        @PostMapping("/too-large")
        void oversized() {
            throw new MaxUploadSizeExceededException(42);
        }

        @PostMapping("/malformed")
        void malformed() {
            throw new MultipartException("invalid part /private/path");
        }
    }
}
