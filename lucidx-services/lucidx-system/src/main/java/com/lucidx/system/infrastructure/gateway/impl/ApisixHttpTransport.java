package com.lucidx.system.infrastructure.gateway.impl;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 管理和调试共享连接，独立限流。超出上限直接关闭响应流，避免无界收集。 */
@Component
final class ApisixHttpTransport implements AutoCloseable, MeterBinder {

	private static final int DEBUG_BYTES = 64 * 1024;

	private static final int ADMIN_BYTES = 4 * 1024 * 1024;

	private static final Set<String> PUBLIC_HEADERS = Set.of(
		"content-type", "content-length", "date", "retry-after", "x-request-id");

	private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
		4, 12, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(128),
		Thread.ofPlatform().daemon().name("lx-apisix-", 0).factory(),
		new ThreadPoolExecutor.AbortPolicy());

	private final HttpClient client;

	private final JdkClientHttpRequestFactory requests;

	private final Semaphore admin = new Semaphore(8);

	private final Semaphore debug = new Semaphore(4);

	ApisixHttpTransport() {
		this.client = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(3))
			.version(HttpClient.Version.HTTP_1_1)
			.executor(this.executor)
			.proxy(HttpClient.Builder.NO_PROXY)
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
		this.requests = new JdkClientHttpRequestFactory(this.client, this.executor);
		// Spring 7 的 JDK 请求工厂会取消等待响应头的 Future 或关闭仍在读取的响应流。
		this.requests.setReadTimeout(Duration.ofSeconds(10));
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		registry.gauge("lucidx.apisix.admin.permits", this.admin, Semaphore::availablePermits);
		registry.gauge("lucidx.apisix.debug.permits", this.debug, Semaphore::availablePermits);
		registry.gauge("lucidx.apisix.workers", this.executor, ThreadPoolExecutor::getActiveCount);
		registry.gauge("lucidx.apisix.queue", this.executor, pool -> pool.getQueue().size());
	}

	@Override
	public void close() {
		this.client.shutdownNow();
		this.executor.shutdownNow();
	}

	Reply exchange(HttpMethod method, URI uri, Map<String, String> headers,
			byte[] body, boolean management) {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("数据库事务内禁止调用 APISIX");
		}
		Semaphore permits = management ? this.admin : this.debug;
		if (!permits.tryAcquire()) {
			throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 调用繁忙");
		}
		try {
			ClientHttpRequest request = this.requests.createRequest(uri, method);
			headers.forEach(request.getHeaders()::set);
			if (body.length > 0) {
				request.getBody().write(body);
			}
			try (ClientHttpResponse response = request.execute();
					InputStream stream = response.getBody()) {
				int status = response.getStatusCode().value();
				if (management && (status < 200 || status >= 300 || !HttpMethod.GET.equals(method))) {
					return new Reply(status, Map.of(), "");
				}
				int limit = management ? ADMIN_BYTES : DEBUG_BYTES;
				byte[] data = stream.readNBytes(limit + 1);
				if (management && data.length > limit) {
					throw new IOException("APISIX 响应超过限制");
				}
				String text = new String(data, 0, Math.min(limit, data.length), StandardCharsets.UTF_8);
				return new Reply(status, management ? Map.of() : publicHeaders(response),
					data.length > limit ? text + "\n...[truncated]" : text);
			}
		}
		catch (IOException | RuntimeException failure) {
			throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 请求未完成", safeCause(failure));
		}
		finally {
			permits.release();
		}
	}

	static IOException safeCause(Exception failure) {
		// 底层异常可能包含带参数的 URI、请求头或响应体，只保留异常类型和调用位置。
		IOException safe = new IOException(failure.getClass().getSimpleName());
		safe.setStackTrace(failure.getStackTrace());
		return safe;
	}

	private static Map<String, List<String>> publicHeaders(ClientHttpResponse response) {
		Map<String, List<String>> result = new LinkedHashMap<>();
		response.getHeaders().forEach((name, values) -> {
			if (PUBLIC_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
				result.put(name, List.copyOf(values));
			}
		});
		return Map.copyOf(result);
	}

	record Reply(int status, Map<String, List<String>> headers, String body) {

		@Override
		public String toString() {
			return "Reply[status=" + this.status + "]";
		}
	}
}
