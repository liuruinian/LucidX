package com.lucidx.auth.audit;

import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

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
        OAuth2Authorization old = delegate.findById(authorization.getId());
        delegate.save(authorization);
        var access = authorization.getToken(OAuth2AccessToken.class);
        var previous = old == null ? null : old.getToken(OAuth2AccessToken.class);
        String operation = access == null ? "auth:code:issue" : previous == null ? "auth:token:issue"
            : access.getToken().getTokenValue().equals(previous.getToken().getTokenValue()) ? "auth:authorization:update" : "auth:token:refresh";
        try {
            record(authorization, operation);
        } catch (RuntimeException error) {
            try {
                delegate.remove(authorization);
                if (old != null) delegate.save(old);
            } catch (RuntimeException restore) {
                log.error("AUTH_AUDIT_ROLLBACK_FAILED errorType={}", restore.getClass().getSimpleName());
            }
            throw error;
        }
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        delegate.remove(authorization);
        record(authorization, "auth:token:revoke");
    }

    @Override
    public OAuth2Authorization findById(String id) {
        return delegate.findById(id);
    }

    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
        return delegate.findByToken(token, type);
    }

    private void record(OAuth2Authorization authorization, String operation) {
        Object attributes = authorization.getAttribute("lx_claims");
        Long tenant = null;
        if (attributes instanceof Map<?, ?> claims && claims.get("tenant_id") != null) {
            try {
                tenant = Long.valueOf(claims.get("tenant_id").toString());
            } catch (NumberFormatException ignored) {
                tenant = null;
            }
        }
        String user = tenant != null ? authorization.getPrincipalName() : null;
        audit.emit(tenant, user, operation, true, Map.of());
    }
}
