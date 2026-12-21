package com.lucidx.bff.auth;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.util.List;

public final class BffDtos {

    private BffDtos() {
    }

    public record LoginRequest(
        String tenantCode,
        String username,
        String password,
        Boolean rememberIdentity
    ) {
    }

    public record CsrfResponse(String csrfToken) {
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
    }

    public record LoginResponse(Profile profile, String csrfToken,
                                @JsonFormat(shape = JsonFormat.Shape.STRING) long expiresIn) {
    }

    public record SessionResponse(Profile profile, String csrfToken,
                                @JsonFormat(shape = JsonFormat.Shape.STRING) long expiresIn) {
    }

    public record TokenResponse(
        String access_token,
        String refresh_token,
        long expires_in,
        String scope,
        String id_token
    ) {
    }

    public record SasAuthorizationCodeRequest(
        String tenantCode,
        String username,
        String password,
        String clientId,
        String clientSecret,
        String redirectUri,
        String scope,
        String state,
        String nonce,
        String codeChallenge,
        String codeChallengeMethod
    ) {
    }

    public record OidcStart(String tenantCode, String state, String nonce, String challenge) {
    }

    public record OidcCallback(SasAuthorizationCodeRequest local, String code, String verifier, String nonce) {
    }

    public record SasAuthorizationCodeResponse(String code, String redirectUri, String username) {
    }

    public record OAuth2ErrorResponse(String error, String error_description) {
    }
}
