package com.lucidx.common.logging.autoconfigure;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.logging.mdc.ReactiveTraceFilter;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import reactor.core.publisher.Mono;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilter;

import static org.assertj.core.api.Assertions.assertThat;

class LxReactiveTraceAutoConfigurationTest {
	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	private static final String PARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

	private final AutoConfigurations configuration = AutoConfigurations.of(LxReactiveTraceAutoConfiguration.class);

	private final ReactiveWebApplicationContextRunner web = new ReactiveWebApplicationContextRunner()
		.withConfiguration(this.configuration);

	@Test
	void createsNewTraceAtEdgeAndRestoresMdcAfterCompletion() {
		this.web.run(context -> {
			assertThat(context).hasSingleBean(ReactiveTraceFilter.class);
			MDC.put("traceId", "previous");
			MDC.put("tenantCode", "previous-tenant");

			try {
				String id = execute(context.getBean(WebFilter.class), PARENT);

				assertThat(id).matches("[a-f0-9]{32}").isNotEqualTo(TRACE_ID);
				assertThat(MDC.get("traceId")).isEqualTo("previous");
				assertThat(MDC.get("tenantCode")).isEqualTo("previous-tenant");
			}
			finally {
				MDC.clear();
			}
		});
	}

	@Test
	void internalHopAcceptsOnlyOneValidW3cParentAndNeverAnInternalHeader() {
		this.web.withPropertyValues("lucidx.logging.trace.accept-traceparent=true")
			.run(context -> {
				WebFilter filter = context.getBean(WebFilter.class);

				assertThat(execute(filter, PARENT)).isEqualTo(TRACE_ID);
				assertThat(execute(filter, PARENT, PARENT)).isNotEqualTo(TRACE_ID);
				for (String invalid : List.of("invalid", PARENT.toUpperCase(java.util.Locale.ROOT),
					PARENT.replace(TRACE_ID, "0".repeat(32)), PARENT.replace("00f067aa0ba902b7", "0".repeat(16)))) {
					assertThat(execute(filter, invalid))
						.matches("[a-f0-9]{32}")
						.isNotEqualTo(TRACE_ID)
						.isNotEqualTo("0".repeat(32));
				}
			});
	}

	private String execute(WebFilter filter, String... parents) {
		MockServerHttpRequest request = MockServerHttpRequest.get("/demo")
			.header(LxConstants.HEADER_TRACE_ID, "spoofed")
			.header("traceparent", parents)
			.header("tracestate", "vendor=spoofed")
			.header("baggage", "tenant=spoofed")
			.build();
		MockServerWebExchange exchange = MockServerWebExchange.from(request);
		AtomicReference<String> captured = new AtomicReference<String>();

		filter.filter(exchange, current -> Mono.deferContextual(context -> {
			String trace = context.get("lucidx.traceId");
			HttpHeaders headers = current.getRequest().getHeaders();

			assertThat(headers.get(LxConstants.HEADER_TRACE_ID)).containsExactly(trace);
			assertThat(headers.containsHeader("traceparent")).isFalse();
			assertThat(headers.containsHeader("tracestate")).isFalse();
			assertThat(headers.containsHeader("baggage")).isFalse();
			assertThat(current.<String>getAttribute("lucidx.traceId")).isEqualTo(trace);
			captured.set(trace);
			current.getAttributes().put("lucidx.verifiedTenantCode", "customer-a");
			current.getResponse().getHeaders().add(LxConstants.HEADER_TRACE_ID, "downstream");
			return current.getResponse().setComplete();
		})).block();

		assertThat(exchange.getResponse().getHeaders().get(LxConstants.HEADER_TRACE_ID))
			.containsExactly(captured.get());
		return captured.get();
	}

	@Test
	void backsOffWhenApplicationIsNotReactive() {
		new ApplicationContextRunner()
			.withConfiguration(this.configuration)
			.run(context -> assertThat(context).doesNotHaveBean(ReactiveTraceFilter.class));
	}

	@Test
	void supportsDisableAndUserOverride() {
		this.web.withPropertyValues("lucidx.logging.trace.enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean(ReactiveTraceFilter.class));

		ReactiveTraceFilter custom = new ReactiveTraceFilter(true);
		this.web.withBean(ReactiveTraceFilter.class, () -> custom)
			.run(context -> assertThat(context.getBean(ReactiveTraceFilter.class)).isSameAs(custom));
	}
}
