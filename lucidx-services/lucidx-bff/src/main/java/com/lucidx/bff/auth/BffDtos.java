package com.lucidx.bff.auth;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import org.jspecify.annotations.Nullable;

public final class BffDtos {

	private BffDtos() {
	}

	public record LoginRequest(
		String tenantCode,
		String username,
		String password,
		@Nullable Boolean rememberIdentity
	) {

		@Override
		public String toString() {
			return "LoginRequest[redacted]";
		}
	}

	public record CsrfResponse(String csrfToken) {

		@Override
		public String toString() {
			return "CsrfResponse[redacted]";
		}
	}

	public record Profile(
		String userId,
		String username,
		String tenantId,
		String tenantCode,
		String isolation,
		List<String> permissions,
		List<String> roles,
		@JsonFormat(shape = JsonFormat.Shape.STRING) long sessionVersion
	) {
		public Profile {
			permissions = List.copyOf(permissions);
			roles = List.copyOf(roles);
		}

		@Override
		public String toString() {
			return "Profile[redacted]";
		}
	}

	public record LoginResponse(Profile profile, String csrfToken,
			@JsonFormat(shape = JsonFormat.Shape.STRING) long expiresIn) {

		@Override
		public String toString() {
			return "LoginResponse[redacted]";
		}
	}

	public record SessionResponse(Profile profile, String csrfToken,
			@JsonFormat(shape = JsonFormat.Shape.STRING) long expiresIn) {

		@Override
		public String toString() {
			return "SessionResponse[redacted]";
		}
	}

	public record TokenResponse(
		String access_token,
		@Nullable String refresh_token,
		long expires_in,
		String scope,
		@Nullable String id_token
	) {

		@Override
		public String toString() {
			return "TokenResponse[redacted]";
		}
	}

	public record SasAuthorizationCodeRequest(
		String tenantCode,
		@Nullable String username,
		@Nullable String password,
		String clientId,
		String clientSecret,
		String redirectUri,
		String scope,
		String state,
		String nonce,
		String codeChallenge,
		String codeChallengeMethod
	) {

		@Override
		public String toString() {
			return "SasAuthorizationCodeRequest[redacted]";
		}
	}

	public record OidcStart(String tenantCode, String state, String nonce, String challenge) {

		@Override
		public String toString() {
			return "OidcStart[redacted]";
		}
	}

	public record OidcCallback(SasAuthorizationCodeRequest local, String code, String verifier, String nonce) {

		@Override
		public String toString() {
			return "OidcCallback[redacted]";
		}
	}

	public record SasAuthorizationCodeResponse(String code, String redirectUri, @Nullable String username) {

		@Override
		public String toString() {
			return "SasAuthorizationCodeResponse[redacted]";
		}
	}

	public record OAuth2ErrorResponse(String error, String error_description) {

		@Override
		public String toString() {
			return "OAuth2ErrorResponse[redacted]";
		}
	}
}
