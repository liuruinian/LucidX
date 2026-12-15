package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ApisixGatewayPort;
import com.lucidx.system.domain.model.value.GatewayDebugResponse;
import com.lucidx.system.infrastructure.config.ApiKeyProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * APISIX 数据面调试客户端：只允许相对 path，目标固定为配置的 APISIX Gateway。
 */
@Component
public class ApisixGatewayClient implements ApisixGatewayPort {

    private static final Set<String> BLOCKED_HEADERS = Set.of(
            "host", "connection", "content-length", "transfer-encoding", "upgrade", "te", "trailer");
    private static final int MAX_BODY_CHARS = 64 * 1024;

    private final ApiKeyProperties properties;
    private final HttpClient httpClient;

    public ApisixGatewayClient(ApiKeyProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public GatewayDebugResponse send(String method, String path, Map<String, String> headers, String body) {
        String base = properties.getApisixGatewayUrl() == null ? "" : properties.getApisixGatewayUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String normalizedPath = path == null ? "" : path.trim();
        if (!normalizedPath.startsWith("/") || normalizedPath.startsWith("//") || normalizedPath.contains("://")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "调试 path 必须是以 / 开头的相对路径");
        }
        String normalizedMethod = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD").contains(normalizedMethod)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "不支持的调试 HTTP 方法");
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(base + normalizedPath))
                    .timeout(Duration.ofSeconds(15));
            if (headers != null) {
                headers.forEach((name, value) -> {
                    if (name == null || value == null || BLOCKED_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                        return;
                    }
                    builder.header(name, value);
                });
            }
            HttpRequest.BodyPublisher publisher = (body == null || body.isEmpty())
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
            builder.method(normalizedMethod, publisher);

            long started = System.nanoTime();
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = (System.nanoTime() - started) / 1_000_000;
            String responseBody = response.body() == null ? "" : response.body();
            if (responseBody.length() > MAX_BODY_CHARS) {
                responseBody = responseBody.substring(0, MAX_BODY_CHARS) + "\n...[truncated]";
            }
            return new GatewayDebugResponse(response.statusCode(), elapsedMs, response.headers().map(), responseBody);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "请求调试被中断");
        } catch (Exception e) {
            throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "请求 APISIX 网关失败: " + safeMessage(e));
        }
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 200 ? message.substring(0, 200) : message;
    }
}
