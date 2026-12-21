package com.lucidx.auth.bff;

import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * BFF 专用 OIDC 内部协作端点：仅在共享内部令牌保护下由 BFF 调用。
 */
@RestController
@RequestMapping("/internal/bff/oidc")
public class OidcAuthorizationController {

	private final OidcProviderClient upstream;
	private final LxCredentialAuthenticator accounts;
	private final LxBffAuthorizationController authorization;

	public OidcAuthorizationController(OidcProviderClient upstream, LxCredentialAuthenticator accounts,
			LxBffAuthorizationController authorization) {
		this.upstream = upstream;
		this.accounts = accounts;
		this.authorization = authorization;
	}

	@PostMapping("/start")
	public R<String> start(@RequestBody Start request) {
		if (request == null || request.tenantCode() == null || request.tenantCode().isBlank()) {
			throw new IllegalArgumentException("租户编码不能为空");
		}
		return R.ok(this.upstream.authorizationUrl(request.tenantCode(), request.state(),
				request.nonce(), request.challenge()));
	}

	@PostMapping("/callback")
	public R<LxBffAuthorizationController.AuthorizationCodeResponse> callback(@RequestBody Callback request) {
		if (request == null || request.local() == null || request.local().tenantCode() == null
			|| request.local().tenantCode().isBlank()) {
			throw new IllegalArgumentException("企业登录回调参数无效");
		}
		String tenant = request.local().tenantCode();
		return this.authorization.authorize(request.local(), () -> {
			String subject = this.upstream.subject(tenant, request.code(), request.verifier(), request.nonce());
			return this.accounts.authenticateOidc(tenant, this.upstream.provider(tenant).issuer().toString(), subject);
		});
	}

	@ExceptionHandler(OAuth2AuthenticationException.class)
	public ResponseEntity<R<Void>> handleAuthenticationError(OAuth2AuthenticationException error) {
		if (OAuth2ErrorCodes.INVALID_GRANT.equals(error.getError().getErrorCode())) {
			return ResponseEntity.status(401)
				.body(R.fail(ErrorCode.UNAUTHORIZED, "企业身份未绑定或用户不可用"));
		}
		return ResponseEntity.status(503)
			.body(R.fail(ErrorCode.REMOTE_CALL_FAILED, "登录服务暂不可用，请稍后重试"));
	}

	@ExceptionHandler(OidcProviderClient.UpstreamUnavailable.class)
	public ResponseEntity<R<Void>> handleUpstreamUnavailable(OidcProviderClient.UpstreamUnavailable error) {
		return ResponseEntity.status(503)
			.body(R.fail(ErrorCode.REMOTE_CALL_FAILED, "企业身份服务暂不可用，请稍后重试"));
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<R<Void>> handleBadRequest(IllegalArgumentException error) {
		String message = switch (String.valueOf(error.getMessage())) {
			case "企业身份令牌无效" -> "企业身份令牌无效";
			case "此租户未启用企业登录" -> "此租户未启用企业登录";
			case "企业登录回调参数无效" -> "企业登录回调参数无效";
			default -> "企业登录请求无效";
		};
		return ResponseEntity.badRequest().body(R.fail(ErrorCode.PARAM_INVALID, message));
	}

	public record Start(String tenantCode, String state, String nonce, String challenge) {
		@Override
		public String toString() {
			return "Start[redacted]";
		}
	}

	public record Callback(LxBffAuthorizationController.AuthorizationCodeRequest local,
			String code, String verifier, String nonce) {
		@Override
		public String toString() {
			return "Callback[redacted]";
		}
	}
}
