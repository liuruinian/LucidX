package com.lucidx.system.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * APISIX Admin API 测试桩：记录请求并返回固定成功响应。
 */
public final class ApisixAdminStub implements AutoCloseable {

    public record RecordedRequest(String method, String path, String apiKey, String body) {
    }

    private final HttpServer server;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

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
        } catch (IOException e) {
            throw new IllegalStateException("无法启动 APISIX Admin Stub", e);
        }
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    public void clear() {
        requests.clear();
    }

    public RecordedRequest last(String method, String pathPrefix) {
        for (int i = requests.size() - 1; i >= 0; i--) {
            RecordedRequest request = requests.get(i);
            if (request.method().equals(method) && request.path().startsWith(pathPrefix)) {
                return request;
            }
        }
        return null;
    }

    public RecordedRequest lastExact(String method, String path) {
        for (int i = requests.size() - 1; i >= 0; i--) {
            RecordedRequest request = requests.get(i);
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
        requests.add(new RecordedRequest(exchange.getRequestMethod(), fullPath,
                exchange.getRequestHeaders().getFirst("X-API-KEY"), body));
        byte[] response;
        if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/routes")) {
            response = "{\"total\":0,\"list\":[]}".getBytes(StandardCharsets.UTF_8);
        } else {
            response = "{\"value\":{}}".getBytes(StandardCharsets.UTF_8);
        }
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
