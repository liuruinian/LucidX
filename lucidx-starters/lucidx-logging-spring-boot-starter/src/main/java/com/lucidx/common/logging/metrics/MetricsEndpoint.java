package com.lucidx.common.logging.metrics;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 独立的监控端口只接受带专用 Bearer 凭据的 GET /metrics，不参与业务路由和会话鉴权。 */
public final class MetricsEndpoint implements AutoCloseable {
	private static final Logger log = LoggerFactory.getLogger(MetricsEndpoint.class);

	private final PrometheusMeterRegistry registry;

	private final byte[] authorization;

	private final HttpServer server;

	private final ThreadPoolExecutor workers;

	public MetricsEndpoint(PrometheusMeterRegistry registry, String address,
		int port, String token) throws IOException {
		if (!Set.of("127.0.0.1", "0.0.0.0", "::1").contains(address) || port < 0 || port > 65535) {
			throw new IllegalArgumentException("指标监听地址或端口不合法");
		}
		if (token == null || !token.matches("[A-Za-z0-9._~+/=-]{32,512}")) {
			throw new IllegalArgumentException("启用指标监听必须提供独立的随机凭据，长度 32 至 512");
		}

		this.registry = registry;
		this.authorization = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
		this.server = HttpServer.create(new InetSocketAddress(address, port), 8);
		this.workers = new ThreadPoolExecutor(
			2, 2, 0, TimeUnit.SECONDS,
			new ArrayBlockingQueue<>(8),
			Thread.ofPlatform().name("lx-metrics-", 1).daemon().factory(),
			new ThreadPoolExecutor.CallerRunsPolicy()
		);
		this.server.createContext("/", this::handle);
		this.server.setExecutor(this.workers);
	}

	public void start() {
		this.server.start();
	}

	public int port() {
		return this.server.getAddress().getPort();
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			Headers headers = exchange.getResponseHeaders();
			headers.set("Cache-Control", "no-store");
			URI uri = exchange.getRequestURI();
			if (!"/metrics".equals(uri.getRawPath()) || uri.getRawQuery() != null) {
				exchange.sendResponseHeaders(404, -1);
				return;
			}
			if (!"GET".equals(exchange.getRequestMethod())) {
				headers.set("Allow", "GET");
				exchange.sendResponseHeaders(405, -1);
				return;
			}

			List<String> values = exchange.getRequestHeaders().get("Authorization");
			if (values == null || values.size() != 1
				|| !MessageDigest.isEqual(this.authorization, values.getFirst().getBytes(StandardCharsets.UTF_8))) {
				headers.set("WWW-Authenticate", "Bearer");
				exchange.sendResponseHeaders(401, -1);
				return;
			}

			headers.set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
			exchange.sendResponseHeaders(200, 0);
			this.registry.scrape(exchange.getResponseBody());
		}
		catch (IOException | RuntimeException failure) {
			log.warn("METRICS_SCRAPE_FAILED errorType={}", failure.getClass().getSimpleName());
			throw failure;
		}
	}

	@Override
	public void close() {
		this.server.stop(0);
		this.workers.shutdownNow();
	}
}
