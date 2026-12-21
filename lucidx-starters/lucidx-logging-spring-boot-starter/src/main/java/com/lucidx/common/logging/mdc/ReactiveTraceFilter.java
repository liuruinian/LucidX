package com.lucidx.common.logging.mdc;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

/** 公网入口重启追踪。仅内网跳可延续 W3C 00 版父链，追踪值不用于身份或授权判断。 */
public final class ReactiveTraceFilter implements WebFilter, Ordered {
	private static final Logger log = LoggerFactory.getLogger(ReactiveTraceFilter.class);

	private static final Pattern PARENT = Pattern.compile("00-([0-9a-f]{32})-([0-9a-f]{16})-[0-9a-f]{2}");

	private final boolean acceptTraceparent;

	public ReactiveTraceFilter(boolean acceptTraceparent) {
		this.acceptTraceparent = acceptTraceparent;
	}

	@Override
	public int getOrder() {
		return -300;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		String id = resolve(exchange.getRequest().getHeaders().get("traceparent"));
		ServerHttpRequest request = exchange.getRequest()
			.mutate()
			.headers(headers -> sanitize(headers, id))
			.build();
		ServerWebExchange current = exchange.mutate()
			.request(request)
			.build();
		current.getAttributes().put(TraceContext.TRACE_ATTRIBUTE, id);
		ServerHttpResponse response = current.getResponse();
		response.beforeCommit(() -> {
			response.getHeaders().set(LxConstants.HEADER_TRACE_ID, id);
			return Mono.empty();
		});

		return Mono.defer(() -> chain.filter(current))
			.contextWrite(context -> context.put(TraceContext.TRACE_ATTRIBUTE, id))
			.doFinally(signal -> record(current, id, signal));
	}

	private String resolve(List<String> parents) {
		if (this.acceptTraceparent && parents != null && parents.size() == 1) {
			Matcher match = PARENT.matcher(parents.getFirst());
			if (match.matches() && TraceContext.isW3cId(match.group(1)) && !"0000000000000000".equals(match.group(2))) {
				return match.group(1);
			}
		}
		return TraceContext.generate();
	}

	private void sanitize(HttpHeaders headers, String id) {
		headers.remove("traceparent");
		headers.remove("tracestate");
		headers.remove("baggage");
		headers.set(LxConstants.HEADER_TRACE_ID, id);
	}

	private void record(ServerWebExchange exchange, String id, SignalType signal) {
		// MDC 只包围同步日志调用，绝不跨越同一事件循环上的其他订阅。
		Map<String, String> previous = LxMdcContext.snapshot();
		try {
			LxMdcContext.clear();
			LxMdcContext.putTraceId(id);
			String tenant = exchange.getAttribute(TraceContext.VERIFIED_TENANT_ATTRIBUTE);
			if (TraceContext.isSafe(tenant)) {
				MDC.put(LxConstants.MDC_TENANT_CODE, tenant);
			}
			HttpStatusCode status = exchange.getResponse().getStatusCode();
			int code = status == null ? 0 : status.value();
			log.info("HTTP_REQUEST status={} signal={}", code, signal);
		}
		finally {
			LxMdcContext.restore(previous);
		}
	}
}
