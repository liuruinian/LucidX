package com.lucidx.common.identity;

import java.net.URI;
import java.util.regex.Pattern;

/** 租户内身份提供方引用，不包含客户端凭据或协议断言。 */
public record IdentityProviderRef(long tenantId, String providerId, IdentityProtocol protocol,
		String issuer) {

	private static final Pattern PROVIDER_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

	public IdentityProviderRef {
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		providerId = requireProviderId(providerId);
		protocol = requireNonNull(protocol, "protocol");
		issuer = requireIssuer(issuer);
	}

	@Override
	public String toString() {
		return "IdentityProviderRef[tenantId=" + this.tenantId + ", providerId=" + this.providerId
			+ ", protocol=" + this.protocol + ", issuer=****]";
	}

	static String requireIdentifier(String value, String field) {
		String normalized = requireText(value, field, 255);
		if (normalized.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException(field + "不能包含控制字符");
		}
		return normalized;
	}

	static String requireProviderId(String value) {
		String normalized = requireIdentifier(value, "providerId");
		if (!PROVIDER_ID.matcher(normalized).matches()) {
			throw new IllegalArgumentException("providerId 格式无效");
		}
		return normalized;
	}

	static String requireText(String value, String field, int maximum) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(field + "不能为空");
		}
		String normalized = value.trim();
		if (normalized.length() > maximum || normalized.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException(field + "长度或格式无效");
		}
		return normalized;
	}

	static String requireIssuer(String value) {
		String normalized = requireText(value, "issuer", 512);
		URI uri;
		try {
			uri = URI.create(normalized);
		}
		catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException("issuer 必须是合法绝对 URI", invalid);
		}
		if (!uri.isAbsolute() || uri.isOpaque() || uri.getHost() == null || uri.getRawUserInfo() != null
				|| uri.getRawQuery() != null || uri.getRawFragment() != null) {
			throw new IllegalArgumentException("issuer 必须是不含凭据、查询参数或片段的绝对 URI");
		}
		return normalized;
	}

	static <T> T requireNonNull(T value, String field) {
		if (value == null) {
			throw new IllegalArgumentException(field + "不能为空");
		}
		return value;
	}
}
