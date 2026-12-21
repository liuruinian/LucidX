package com.lucidx.system.support;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * APISIX Admin API 测试桩：记录请求并返回固定成功响应。
 */
public final class ApisixAdminStub implements AutoCloseable {

	private final HttpServer server;
	private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

	private volatile Reply reply;

	public void respond(int status, String content) {
		this.reply = new Reply(status, content);
	}

	private ApisixAdminStub(HttpServer server) {
		this.server = server;
	}

	public static ApisixAdminStub start() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			ApisixAdminStub stub = new ApisixAdminStub(server);
			server.createContext("/apisix/admin", stub::handle);
			server.start();
			return stub;
		}
		catch (IOException failure) {
			throw new IllegalStateException("无法启动 APISIX Admin Stub", failure);
		}
	}

	public String url() {
		return "http://127.0.0.1:" + this.server.getAddress().getPort();
	}

	public List<RecordedRequest> requests() {
		return List.copyOf(this.requests);
	}

	public void clear() {
		this.reply = null;
		this.requests.clear();
	}

	public RecordedRequest last(String method, String pathPrefix) {
		for (int index = this.requests.size() - 1; index >= 0; index--) {
			RecordedRequest request = this.requests.get(index);
			if (request.method().equals(method) && request.path().startsWith(pathPrefix)) {
				return request;
			}
		}
		return null;
	}

	public RecordedRequest lastExact(String method, String path) {
		for (int index = this.requests.size() - 1; index >= 0; index--) {
			RecordedRequest request = this.requests.get(index);
			if (request.method().equals(method) && request.path().equals(path)) {
				return request;
			}
		}
		return null;
	}

	private void handle(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String path = exchange.getRequestURI().getPath();
		String query = exchange.getRequestURI().getQuery();
		String fullPath = query == null ? path : path + "?" + query;
		this.requests.add(new RecordedRequest(exchange.getRequestMethod(), fullPath,
			exchange.getRequestHeaders().getFirst("X-API-KEY"), body));
		Reply current = this.reply;
		byte[] response;
		if (current != null) {
			response = current.content().getBytes(StandardCharsets.UTF_8);
		}
		else if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/routes")) {
			response = "{\"total\":0,\"list\":[]}".getBytes(StandardCharsets.UTF_8);
		}
		else {
			response = "{\"value\":{}}".getBytes(StandardCharsets.UTF_8);
		}
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(current == null ? 200 : current.status(), response.length);
		exchange.getResponseBody().write(response);
		exchange.close();
	}

	@Override
	public void close() {
		this.server.stop(0);
	}

	private record Reply(int status, String content) {
	}

	public record RecordedRequest(String method, String path, String apiKey, String body) {
		@Override
		public String toString() {
			return "RecordedRequest[redacted]";
		}
	}
}
