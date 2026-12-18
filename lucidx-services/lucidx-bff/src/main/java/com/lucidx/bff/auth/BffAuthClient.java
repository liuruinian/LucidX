package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@Component
public class BffAuthClient {

    private static final Logger log = LoggerFactory.getLogger(BffAuthClient.class);

    private final WebClient authWebClient;
    private final LxBffProperties properties;
    private final ObjectMapper objectMapper;

    public BffAuthClient(WebClient authWebClient, LxBffProperties properties, ObjectMapper objectMapper) {
        this.authWebClient = authWebClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    private static MultiValueMap<String, String> formData(Map<String, String> values) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        values.forEach(form::add);
        return form;
    }

    public Mono<BffDtos.SasAuthorizationCodeResponse> issueCode(BffDtos.SasAuthorizationCodeRequest request) {
        return postInternal("/internal/bff/authorize", request, new ParameterizedTypeReference<>() {
        });
    }

    public Mono<String> oidcStart(BffDtos.OidcStart request) {
        return postInternal("/internal/bff/oidc/start", request, new ParameterizedTypeReference<>() {
        });
    }

    public Mono<BffDtos.SasAuthorizationCodeResponse> oidcCallback(BffDtos.OidcCallback request) {
        return postInternal("/internal/bff/oidc/callback", request, new ParameterizedTypeReference<>() {
        });
    }

    private <T> Mono<T> postInternal(String path, Object request, ParameterizedTypeReference<R<T>> type) {
        return authWebClient.post()
            .uri(path)
            .header("X-Lx-Internal-Token", properties.getAuth().getInternalToken())
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(request)
            .retrieve()
            .bodyToMono(type)
            .flatMap(envelope -> {
                if (envelope.isSuccess() && envelope.data() != null) {
                    return Mono.just(envelope.data());
                }
                return Mono.error(internalEnvelopeError(envelope.code(), envelope.msg()));
            })
            .onErrorMap(error -> mapError(error, false, true));
    }

    private Throwable internalEnvelopeError(int code, String message) {
        if (code == 401) {
            return new BffException(HttpStatus.UNAUTHORIZED, 401,
                message == null || message.isBlank() ? "租户编码、用户名或密码不正确" : message);
        }
        if (code == 1001) {
            return new BffException(HttpStatus.BAD_REQUEST, 1001,
                message == null || message.isBlank() ? "登录请求无效" : message);
        }
        return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试");
    }

    public Mono<BffDtos.TokenResponse> exchangeCode(String code, String verifier) {
        return authWebClient.post()
            .uri("/oauth2/token")
            .headers(headers -> headers.setBasicAuth(
                properties.getAuth().getClientId(), properties.getAuth().getClientSecret()))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(org.springframework.web.reactive.function.BodyInserters
                .fromFormData(formData(Map.of(
                    "grant_type", "authorization_code",
                    "code", code,
                    "redirect_uri", properties.getAuth().getRedirectUri(),
                    "code_verifier", verifier))))
            .retrieve()
            .bodyToMono(BffDtos.TokenResponse.class)
            .onErrorMap(error -> mapError(error, false));
    }

    public Mono<BffDtos.TokenResponse> refresh(String refreshToken) {
        return authWebClient.post()
            .uri("/oauth2/token")
            .headers(headers -> headers.setBasicAuth(
                properties.getAuth().getClientId(), properties.getAuth().getClientSecret()))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(org.springframework.web.reactive.function.BodyInserters
                .fromFormData(formData(Map.of(
                    "grant_type", "refresh_token",
                    "refresh_token", refreshToken))))
            .retrieve()
            .bodyToMono(BffDtos.TokenResponse.class)
            .onErrorMap(error -> mapError(error, true));
    }

    public Mono<Void> revokeRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return Mono.empty();
        return authWebClient.post()
            .uri("/oauth2/revoke")
            .headers(headers -> headers.setBasicAuth(
                properties.getAuth().getClientId(), properties.getAuth().getClientSecret()))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(org.springframework.web.reactive.function.BodyInserters
                .fromFormData(formData(Map.of(
                    "token", refreshToken,
                    "token_type_hint", "refresh_token"))))
            .retrieve()
            .toBodilessEntity()
            .onErrorMap(error -> mapError(error, true))
            .then();
    }

    private Throwable mapError(Throwable error, boolean refreshOperation) {
        return mapError(error, refreshOperation, false);
    }

    private Throwable mapError(Throwable error, boolean refreshOperation, boolean internalOperation) {
        if (error instanceof BffException) return error;
        log.warn("授权服务调用失败: type={}", error.getClass().getSimpleName());
        if (error instanceof org.springframework.web.reactive.function.client.WebClientResponseException responseError) {
            String body = responseError.getResponseBodyAsString(StandardCharsets.UTF_8);
            String oauthError = readText(body, "error");
            JsonNode envelope = readNode(body);
            if (envelope != null && envelope.has("code")) {
                int code = envelope.get("code").asInt(0);
                String message = readText(body, "msg");
                if (code == 401) {
                    if (internalOperation && "内部认证失败".equals(message)) {
                        log.warn("授权服务内部认证失败: 请检查 BFF 的 INTERNAL_API_TOKEN 是否与 lucidx-auth 一致");
                        return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试");
                    }
                    if (refreshOperation) {
                        return new BffException(HttpStatus.UNAUTHORIZED, 401, "登录状态已失效，请重新登录", null, true);
                    }
                    return new BffException(HttpStatus.UNAUTHORIZED, 401,
                        internalOperation && message != null && !message.isBlank()
                            ? message : "租户编码、用户名或密码不正确");
                }
                if (internalOperation && code == 1001) {
                    return new BffException(HttpStatus.BAD_REQUEST, 1001,
                        message == null || message.isBlank() ? "登录请求无效" : message);
                }
                if (code == 1005 || code >= 500) {
                    return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试");
                }
            }
            if ("invalid_grant".equals(oauthError)) {
                return refreshOperation
                    ? new BffException(HttpStatus.UNAUTHORIZED, 401, "登录状态已失效，请重新登录", null, true)
                    : new BffException(HttpStatus.UNAUTHORIZED, 401, "租户编码、用户名或密码不正确");
            }
            if ("invalid_client".equals(oauthError) || "server_error".equals(oauthError)) {
                return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试");
            }
        }
        return new BffException(HttpStatus.BAD_GATEWAY, 1005, "登录服务连接失败，请稍后重试");
    }

    private JsonNode readNode(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readTree(json);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String readText(String json, String field) {
        JsonNode node = readNode(json);
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
