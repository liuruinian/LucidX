package com.lucidx.common.resilience;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;

/** 每次订阅独立取值。构造请求与写入网络可能发生在不同线程。 */
final class InternalTraceHeaders implements ExchangeFilterFunction {
	@Override
	public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
		return Mono.deferContextual(context -> {
			String trace = context.getOrDefault(TraceContext.TRACE_ATTRIBUTE, null);
			ClientRequest internal = ClientRequest.from(request)
				.headers(headers -> replace(headers, trace))
				.build();
			return next.exchange(internal);
		});
	}

	private void replace(HttpHeaders headers, String trace) {
		headers.remove(LxConstants.HEADER_TRACE_ID);
		headers.remove("traceparent");
		headers.remove("tracestate");
		headers.remove("baggage");
		if (TraceContext.isW3cId(trace)) {
			String parent = TraceContext.generate().substring(0, 16);
			headers.set("traceparent", "00-" + trace + "-" + parent + "-00");
			headers.set(LxConstants.HEADER_TRACE_ID, trace);
		}
	}
}
