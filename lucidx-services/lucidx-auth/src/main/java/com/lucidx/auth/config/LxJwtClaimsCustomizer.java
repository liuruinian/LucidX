package com.lucidx.auth.config;

import java.util.HashMap;
import java.util.Map;

import com.lucidx.auth.password.LxPasswordGrantAuthenticationToken;
import org.jspecify.annotations.Nullable;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

/**
 * 把 LucidX 的业务 claims 写进 access_token。
 *
 * <p>claims 两个来源：</p>
 * <ol>
 *   <li>密码模式首次签发：{@link LxPasswordGrantAuthenticationToken} 的附加参数（{@code lx_claims}）；</li>
 *   <li>刷新令牌：授权记录上的同名属性（SAS 刷新时会重建 token context，授权记录上的属性是唯一可靠来源）。</li>
 * </ol>
 *
 * <p>只对 access_token 生效：refresh_token 保持不透明字符串语义，id_token 不在 v0.1 范围。</p>
 */
public class LxJwtClaimsCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {

	@Override
	public void customize(JwtEncodingContext context) {
		if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
			return;
		}
		extractClaims(context).forEach((name, value) -> context.getClaims().claim(name, value));
	}

	private Map<String, Object> extractClaims(JwtEncodingContext context) {
		Authentication grant = context.getAuthorizationGrant();
		if (grant instanceof LxPasswordGrantAuthenticationToken passwordGrant) {
			Object current = passwordGrant.getAdditionalParameters()
				.get(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS);
			if (current != null) {
				return asMap(current);
			}
		}
		OAuth2Authorization authorization = context.getAuthorization();
		if (authorization == null) {
			return Map.of();
		}
		return asMap(authorization.getAttribute(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS));
	}

	private static Map<String, Object> asMap(@Nullable Object value) {
		if (value == null) {
			return Map.of();
		}
		if (!(value instanceof Map<?, ?> claims)) {
			throw new IllegalArgumentException("令牌声明格式无效");
		}
		Map<String, Object> validated = new HashMap<>();
		claims.forEach((key, claim) -> {
			if (!(key instanceof String name) || name.isBlank() || claim == null) {
				throw new IllegalArgumentException("令牌声明格式无效");
			}
			validated.put(name, claim);
		});
		return Map.copyOf(validated);
	}

}
