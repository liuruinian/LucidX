package com.lucidx.ai.infrastructure.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/** Issue and verify short-lived visitor tokens without persisting raw tokens. */
@Component
public class VisitorTokenService {
	private final byte[] secret;

	public VisitorTokenService(com.lucidx.ai.config.AiProperties properties) {
		String value = properties.getPublicTokenSecret();
		if (value == null || value.isBlank()) {
			this.secret = new byte[0];
		}
		else {
			this.secret = value.getBytes(StandardCharsets.UTF_8).clone();
		}
	}

	public String issue(UUID visitorId, UUID agentId, long expiresAtEpochSeconds) {
		if (this.secret.length == 0) {
			throw new IllegalStateException("公开访客令牌密钥未配置");
		}
		String payload = visitorId + "." + agentId + "." + expiresAtEpochSeconds;
		return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
			+ "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(payload));
	}

	public TokenClaims verify(String token) {
		if (this.secret.length == 0 || token == null) {
			throw new IllegalArgumentException("访客令牌无效");
		}
		String[] parts = token.split("\\.", -1);
		if (parts.length != 2) {
			throw new IllegalArgumentException("访客令牌格式无效");
		}
		String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
		byte[] provided = Base64.getUrlDecoder().decode(parts[1]);
		if (!MessageDigest.isEqual(sign(payload), provided)) {
			throw new IllegalArgumentException("访客令牌签名无效");
		}
		String[] fields = payload.split("\\.", -1);
		if (fields.length != 3) {
			throw new IllegalArgumentException("访客令牌内容无效");
		}
		long expires = Long.parseLong(fields[2]);
		if (expires < System.currentTimeMillis() / 1000) {
			throw new IllegalArgumentException("访客令牌已过期");
		}
		return new TokenClaims(UUID.fromString(fields[0]), UUID.fromString(fields[1]), expires);
	}

	public static String hash(String token) {
		try {
			return Base64.getUrlEncoder().withoutPadding().encodeToString(
				MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		}
		catch (java.security.NoSuchAlgorithmException failure) {
			throw new IllegalStateException("摘要算法不可用", failure);
		}
	}

	private byte[] sign(String payload) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(this.secret, "HmacSHA256"));
			return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
		}
		catch (java.security.GeneralSecurityException failure) {
			throw new IllegalStateException("令牌签名失败", failure);
		}
	}

	public record TokenClaims(UUID visitorId, UUID agentId, long expiresAtEpochSeconds) { }
}
