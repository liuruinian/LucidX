package com.lucidx.common.gateway.filter;

import java.util.Locale;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.gateway.property.LxGatewayProperties;
import reactor.core.publisher.Mono;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;

/**
 * 剥离客户端伪造的内部标记头（{@code X-Lx-*}）。
 *
 * <p>为什么必须做：{@code X-Lx-*} 是网关与服务之间约定的内部语义（traceId、灰度、真实操作者…），
 * 如果允许客户端自带，任何人都能伪造"我是灰度用户"或"我的 traceId 是别人那条"。
 * 网关是唯一入口，在这一层一次剥干净，下游就不必反复校验。</p>
 *
 * <p>注意：{@code X-Tenant-ID} 不剥——它是客户端的合法输入（超管代入企业），
 * 由下游结合 JWT 校验权限；剥掉反而让代入功能失效。</p>
 */
public class LxHeaderSanitizeFilter implements GlobalFilter, Ordered {
	/**
	 * 尽早执行：后续过滤器（灰度、日志）看到的头必须是净化后的
	 */
	public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 100;

	private final LxGatewayProperties properties;

	public LxHeaderSanitizeFilter(LxGatewayProperties properties) {
		this.properties = properties;
	}

	/**
	 * 移除所有 {@code X-Lx-*} 头；{@code keepHeader}（租户头）保留。
	 */
	static void strip(HttpHeaders headers, String keepHeader) {
		String prefix = LxConstants.HEADER_PREFIX.toLowerCase(Locale.ROOT);
		HttpHeaders kept = new HttpHeaders();
		headers.forEach((name, values) -> {
			String lower = name.toLowerCase(Locale.ROOT);
			boolean internal = lower.startsWith(prefix);
			boolean tenantHeader = keepHeader != null && name.equalsIgnoreCase(keepHeader);
			if (!internal || tenantHeader) {
				kept.put(name, values);
			}
		});
		headers.clear();
		headers.putAll(kept);
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		if (!this.properties.getSanitize().isEnabled()) {
			return chain.filter(exchange);
		}
		String trace = exchange.getAttribute(TraceContext.TRACE_ATTRIBUTE);
		ServerHttpRequest sanitized = exchange.getRequest()
			.mutate()
			.headers(headers -> {
				strip(headers, this.properties.getTenantHeader());
				if (TraceContext.isW3cId(trace)) {
					headers.set(LxConstants.HEADER_TRACE_ID, trace);
				}
			})
			.build();
		ServerWebExchange forwarded = exchange.mutate()
			.request(sanitized)
			.build();
		return chain.filter(forwarded);
	}

	@Override
	public int getOrder() {
		return ORDER;
	}
}
