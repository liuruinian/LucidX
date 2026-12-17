package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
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

    public Mono<BffDtos.SasAuthorizationCodeResponse> issueCode(BffDtos.SasAuthorizationCodeRequest request) {
        return authWebClient.post()
                .uri("/internal/bff/authorize")
                .header("X-Lx-Internal-Token", properties.getAuth().getInternalToken())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<R<BffDtos.SasAuthorizationCodeResponse>>() {
                })
                .flatMap(envelope -> {
                    if (envelope.isSuccess() && envelope.data() != null) {
                        return Mono.just(envelope.data());
                    }
                    return Mono.error(new BffException(HttpStatus.UNAUTHORIZED, 401,
                            "租户编码、用户名或密码不正确"));
                })
                .onErrorMap(error -> mapError(error, false, true));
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
                if (code == 401) {
                    if (internalOperation) {
                        log.warn("授权服务内部认证失败: 请检查 BFF 的 INTERNAL_API_TOKEN 是否与 lucidx-auth 一致");
                        return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试");
                    }
                    return refreshOperation
                            ? new BffException(HttpStatus.UNAUTHORIZED, 401, "登录状态已失效，请重新登录", null, true)
                            : new BffException(HttpStatus.UNAUTHORIZED, 401, "租户编码、用户名或密码不正确");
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

    private static MultiValueMap<String, String> formData(Map<String, String> values) {
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        values.forEach(form::add);
        return form;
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
