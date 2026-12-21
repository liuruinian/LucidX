package com.lucidx.auth.config;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import feign.RequestTemplate;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FeignTraceTest {
	@Test
	void replacesCallerTraceWithCurrentRequestAndDropsStaleTraceWhenAbsent() {
		LxInternalTokenInterceptor interceptor = new LxInternalTokenInterceptor("fixture");
		RequestTemplate request = new RequestTemplate();
		request.header(LxConstants.HEADER_TRACE_ID, "spoofed");

		try {
			TraceContext.set("verified-trace");
			interceptor.apply(request);

			assertThat(request.headers().get(LxConstants.HEADER_TRACE_ID)).containsExactly("verified-trace");
		}
		finally {
			TraceContext.clear();
		}

		interceptor.apply(request);

		assertThat(request.headers()).doesNotContainKey(LxConstants.HEADER_TRACE_ID);
	}
}
