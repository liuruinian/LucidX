package com.lucidx.system.infrastructure.gateway.impl;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ApisixGatewayPort;
import com.lucidx.system.domain.model.value.GatewayDebugResponse;
import com.lucidx.system.infrastructure.config.ApiKeyProperties;
import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/** 调试只能到配置的数据面，保留签名所需的原始路径和查询串。 */
@Component
public class ApisixGatewayClient implements ApisixGatewayPort {

	private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD");

	private static final int MAX_BYTES = 64 * 1024;

	private final URI gateway;

	private final ApisixHttpTransport transport;

	public ApisixGatewayClient(ApiKeyProperties properties, ApisixHttpTransport transport) {
		this.gateway = properties.gatewayEndpoint();
		this.transport = transport;
	}

	@Override
	public GatewayDebugResponse send(String method, String path,
			@Nullable Map<String, String> headers, @Nullable String body) {
		String verb = method == null ? "" : method.toUpperCase(Locale.ROOT);
		if (!METHODS.contains(verb)) {
			throw ServiceException.paramInvalid("不支持的调试 HTTP 方法");
		}
		URI uri = target(path);
		if (body != null && body.length() > MAX_BYTES) {
			throw ServiceException.paramInvalid("调试请求体过大");
		}
		byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
		if (bytes.length > MAX_BYTES) {
			throw ServiceException.paramInvalid("调试请求体过大");
		}
		long started = System.nanoTime();
		ApisixHttpTransport.Reply response = this.transport.exchange(
			HttpMethod.valueOf(verb), uri, signedHeaders(headers), bytes, false);
		long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
		return new GatewayDebugResponse(response.status(), duration, response.headers(), response.body());
	}

	private URI target(String path) {
		if (path == null || path.length() > 512 || !path.startsWith("/") || path.startsWith("//")) {
			throw ServiceException.paramInvalid("调试路径无效");
		}
		try {
			URI relative = new URI(path);
			String raw = relative.getRawPath().toLowerCase(Locale.ROOT);
			if (relative.isAbsolute() || relative.getRawAuthority() != null || relative.getRawFragment() != null
					|| !relative.normalize().equals(relative) || raw.contains("%2e") || raw.contains("%5c")
					|| raw.startsWith("/../") || raw.equals("/..")
					|| raw.contains("%2f") || raw.contains("%25") || raw.contains("://")
					|| relative.getPath().chars().anyMatch(Character::isISOControl)) {
				throw ServiceException.paramInvalid("调试路径无效");
			}
			return ApiKeyProperties.target(this.gateway, path);
		}
		catch (URISyntaxException invalid) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "调试路径无效",
				ApisixHttpTransport.safeCause(invalid));
		}
	}

	private static Map<String, String> signedHeaders(@Nullable Map<String, String> headers) {
		if (headers == null || headers.isEmpty()) {
			return Map.of();
		}
		if (headers.size() > 16) {
			throw ServiceException.paramInvalid("调试请求头过多");
		}
		Map<String, String> result = new HashMap<>();
		headers.forEach((key, value) -> {
			boolean date = "Date".equalsIgnoreCase(key);
			boolean authorization = "Authorization".equalsIgnoreCase(key);
			if (date || authorization) {
				if (value == null || value.length() > 2048 || value.chars().anyMatch(Character::isISOControl)
						|| (authorization && !value.startsWith("Signature "))
						|| result.putIfAbsent(date ? "Date" : "Authorization", value) != null) {
					throw ServiceException.paramInvalid("调试请求头无效");
				}
			}
		});
		return Map.copyOf(result);
	}
}
