package com.lucidx.auth.audit;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

/**
 * 在现有授权存储上装饰持久审计，不改变键空间或引入 JDBC；入队失败不返回可用令牌。
 */
public class AuditAuthorizationService implements OAuth2AuthorizationService {
	private static final Logger log = LoggerFactory.getLogger(AuditAuthorizationService.class);
	private final OAuth2AuthorizationService delegate;
	private final AuthAuditService audit;

	public AuditAuthorizationService(OAuth2AuthorizationService delegate, AuthAuditService audit) {
		this.delegate = delegate;
		this.audit = audit;
	}

	@Override
	public void save(OAuth2Authorization authorization) {
		OAuth2Authorization old = this.delegate.findById(authorization.getId());
		Runnable compensation = persist(authorization, old);
		boolean revoked = revoked(authorization);
		try {
			record(authorization, revoked ? "auth:token:revoke" : operation(authorization, old));
		}
		catch (RuntimeException error) {
			// 审计不可用时不返回新凭证，撤销则保持失效，绝不能以补偿为由恢复令牌。
			if (!revoked) {
				try {
					compensation.run();
				}
				catch (RuntimeException restore) {
					error.addSuppressed(restore);
					log.error("AUTH_AUDIT_ROLLBACK_FAILED errorType={}", restore.getClass().getSimpleName());
				}
			}
			throw error;
		}
	}

	private Runnable persist(OAuth2Authorization next, OAuth2Authorization old) {
		if (this.delegate instanceof ConditionalAuthorizationStore store) {
			return store.saveWithCompensation(next, old);
		}
		this.delegate.save(next);
		return () -> {
			this.delegate.remove(next);
			if (old != null) {
				this.delegate.save(old);
			}
		};
	}

	private static boolean revoked(OAuth2Authorization authorization) {
		OAuth2Authorization.Token<OAuth2AccessToken> access = authorization.getAccessToken();
		OAuth2Authorization.Token<OAuth2RefreshToken> refresh = authorization.getRefreshToken();
		OAuth2Authorization.Token<OAuth2AuthorizationCode> code = authorization
				.getToken(org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode.class);
		return access != null && access.isInvalidated()
			|| refresh != null && refresh.isInvalidated()
			|| access == null && code != null && code.isInvalidated();
	}

	private static String operation(OAuth2Authorization authorization, OAuth2Authorization old) {
		OAuth2Authorization.Token<OAuth2AccessToken> access = authorization.getAccessToken();
		if (access == null) {
			return "auth:code:issue";
		}
		OAuth2Authorization.Token<OAuth2AccessToken> previous = old == null ? null : old.getAccessToken();
		if (previous == null) {
			return "auth:token:issue";
		}
		if (access.getToken().getTokenValue().equals(previous.getToken().getTokenValue())) {
			return "auth:authorization:update";
		}
		return "auth:token:refresh";
	}

	@Override
	public void remove(OAuth2Authorization authorization) {
		this.delegate.remove(authorization);
		record(authorization, "auth:token:revoke");
	}

	@Override
	public OAuth2Authorization findById(String id) {
		return this.delegate.findById(id);
	}

	@Override
	public OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
		return this.delegate.findByToken(token, type);
	}

	private void record(OAuth2Authorization authorization, String operation) {
		Object attributes = authorization.getAttribute("lx_claims");
		Long tenant = null;
		if (attributes instanceof Map<?, ?> claims && claims.get("tenant_id") != null) {
			try {
				tenant = Long.valueOf(claims.get("tenant_id").toString());
			}
			catch (NumberFormatException ignored) {
				tenant = null;
			}
		}
		String user = tenant != null ? authorization.getPrincipalName() : null;
		this.audit.emit(tenant, user, operation, true, Map.of());
	}
}
