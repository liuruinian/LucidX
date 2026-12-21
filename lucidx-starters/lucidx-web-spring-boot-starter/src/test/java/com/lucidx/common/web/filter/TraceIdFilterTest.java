package com.lucidx.common.web.filter;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.web.property.LxWebProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;

import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class TraceIdFilterTest {
	@Test
	void logsStatusWithoutRequestDetailsAndCleansTheVerifiedTenant(CapturedOutput output) throws Exception {
		TraceIdFilter filter = new TraceIdFilter(new LxWebProperties.Trace());
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/sensitive-path");
		request.setQueryString("code=untrusted");
		MockHttpServletResponse response = new MockHttpServletResponse();

		filter.doFilter(request, response, (req, res) -> {
			req.setAttribute("lucidx.verifiedTenantCode", "fixture");
			response.setStatus(403);
		});

		assertThat(output.getAll())
			.contains("HTTP_REQUEST status=403")
			.doesNotContain("sensitive-path", "untrusted");
		assertThat(MDC.get(LxConstants.MDC_TENANT_CODE)).isNull();
	}

	@Test
	void replacesInvalidOrDuplicateTraceIdsAndClearsMdc() throws Exception {
		TraceIdFilter filter = new TraceIdFilter(new LxWebProperties.Trace());
		for (String value : new String[] {"untrusted user", "token=raw", "a".repeat(65), "duplicate"}) {
			MockHttpServletRequest request = new MockHttpServletRequest();
			MockHttpServletResponse response = new MockHttpServletResponse();
			request.addHeader(LxConstants.HEADER_TRACE_ID, value);
			if (value.equals("duplicate")) {
				request.addHeader(LxConstants.HEADER_TRACE_ID, "second");
			}

			filter.doFilter(request, response, (req, res) -> {
				String trace = TraceContext.get();

				assertThat(trace).matches("[a-f0-9]{32}");
				assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).isEqualTo(trace);
				assertThat(response.getHeader(LxConstants.HEADER_TRACE_ID)).isEqualTo(trace);
			});

			assertThat(TraceContext.get()).isNull();
			assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).isNull();
		}
	}
}
