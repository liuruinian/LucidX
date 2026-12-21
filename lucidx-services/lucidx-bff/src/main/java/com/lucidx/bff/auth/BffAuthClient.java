package com.lucidx.bff.auth;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

@Component
public class BffAuthClient {

	private static final Logger log = LoggerFactory.getLogger(BffAuthClient.class);

	private static final String INVALID = "租户编码、用户名或密码不正确";

	private static final String UNAVAILABLE = "登录服务暂不可用，请稍后重试";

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
		return this.authWebClient.post()
			.uri(path)
			.header("X-Lx-Internal-Token", this.properties.getAuth().getInternalToken())
			.contentType(MediaType.APPLICATION_JSON)
			.bodyValue(request)
			.retrieve()
			.bodyToMono(type)
			.flatMap(envelope -> {
				if (envelope.isSuccess() && envelope.data() != null) {
					return Mono.just(envelope.data());
				}
				return Mono.error(internalEnvelopeError(envelope.code(), envelope.msg(), null));
			})
			.onErrorMap(error -> mapError(error, false, true));
	}

	public Mono<BffDtos.TokenResponse> exchangeCode(String code, String verifier) {
		return this.authWebClient.post()
			.uri("/oauth2/token")
			.headers(headers -> headers.setBasicAuth(
				this.properties.getAuth().getClientId(), this.properties.getAuth().getClientSecret()))
			.contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.body(BodyInserters
				.fromFormData(formData(Map.of(
					"grant_type", "authorization_code",
					"code", code,
					"redirect_uri", this.properties.getAuth().getRedirectUri(),
					"code_verifier", verifier))))
			.retrieve()
			.bodyToMono(BffDtos.TokenResponse.class)
			.onErrorMap(error -> mapError(error, false));
	}

	public Mono<BffDtos.TokenResponse> refresh(String refreshToken) {
		return this.authWebClient.post()
			.uri("/oauth2/token")
			.headers(headers -> headers.setBasicAuth(
				this.properties.getAuth().getClientId(), this.properties.getAuth().getClientSecret()))
			.contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.body(BodyInserters
				.fromFormData(formData(Map.of(
					"grant_type", "refresh_token",
					"refresh_token", refreshToken))))
			.retrieve()
			.bodyToMono(BffDtos.TokenResponse.class)
			.onErrorMap(error -> mapError(error, true));
	}

	public Mono<Void> revokeRefreshToken(@Nullable String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank()) {
			return Mono.empty();
		}
		return this.authWebClient.post()
			.uri("/oauth2/revoke")
			.headers(headers -> headers.setBasicAuth(
				this.properties.getAuth().getClientId(), this.properties.getAuth().getClientSecret()))
			.contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.body(BodyInserters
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
		if (error instanceof BffException) {
			return error;
		}
		log.warn("授权服务调用失败 errorType={}", error.getClass().getSimpleName());
		if (error instanceof WebClientResponseException response) {
			String body = response.getResponseBodyAsString(StandardCharsets.UTF_8);
			try {
				JsonNode envelope = this.objectMapper.readTree(body);
				if (envelope != null && envelope.isObject()) {
					return responseFailure(response, envelope, refreshOperation, internalOperation);
				}
			}
			catch (JacksonException invalid) {
				BffException failure = badGateway(error);
				failure.addSuppressed(invalid);
				return failure;
			}
		}
		return badGateway(error);
	}

	private BffException responseFailure(Throwable cause, JsonNode envelope,
			boolean refresh, boolean internal) {
		int code = envelope.path("code").asInt(0);
		if (internal && code != 0) {
			return internalEnvelopeError(code, envelope.path("msg").stringValue(""), cause);
		}
		String oauthError = envelope.path("error").stringValue("");
		if (code == 401 || "invalid_grant".equals(oauthError)) {
			if (refresh) {
				return new BffException(HttpStatus.UNAUTHORIZED, 401,
					"登录状态已失效，请重新登录", null, true, cause);
			}
			return new BffException(HttpStatus.UNAUTHORIZED, 401, INVALID, cause);
		}
		if (code >= 500 || "invalid_client".equals(oauthError) || "server_error".equals(oauthError)) {
			return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, UNAVAILABLE, cause);
		}
		return badGateway(cause);
	}

	// 内部服务只允许返回已定义的业务提示。协议错误、异常细节和任意其他文本都不透传。
	private BffException internalEnvelopeError(int code, @Nullable String message,
			@Nullable Throwable cause) {
		if (code == 401 && !"内部认证失败".equals(message)) {
			String text = "企业身份未绑定或用户不可用".equals(message) ? "企业身份未绑定或用户不可用" : INVALID;
			return new BffException(HttpStatus.UNAUTHORIZED, 401, text, cause);
		}
		if (code == 1001) {
			String text = switch (message) {
				case "企业身份令牌无效", "此租户未启用企业登录", "企业登录回调参数无效", "企业登录请求无效" -> message;
				case null, default -> "登录请求无效";
			};
			return new BffException(HttpStatus.BAD_REQUEST, 1001, text, cause);
		}
		return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, UNAVAILABLE, cause);
	}

	private BffException badGateway(Throwable error) {
		return new BffException(HttpStatus.BAD_GATEWAY, 1005, "登录服务连接失败，请稍后重试", error);
	}
}
