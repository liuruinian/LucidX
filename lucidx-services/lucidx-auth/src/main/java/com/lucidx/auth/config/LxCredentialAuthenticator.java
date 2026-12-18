package com.lucidx.auth.config;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.constant.LxConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 登录凭证校验：密码模式与 BFF 授权码适配共用同一套租户/用户/权限快照逻辑。
 *
 * <p>所有可预期的认证失败统一收敛为 invalid_grant，不区分租户、用户或密码错误；
 * 未知用户执行 dummy BCrypt，缩小时间侧信道；远端故障失败关闭且不向上游透传内部原因。</p>
 */
@Service
public class LxCredentialAuthenticator {

    private static final Logger log = LoggerFactory.getLogger(LxCredentialAuthenticator.class);

    private final RemoteTenantService remoteTenantService;
    private final RemoteUserService remoteUserService;
    private final RemotePermissionService remotePermissionService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String dummyPasswordHash;
    private final com.lucidx.auth.audit.AuthAuditService audit;

    public LxCredentialAuthenticator(RemoteTenantService remoteTenantService,
                                     RemoteUserService remoteUserService,
                                     RemotePermissionService remotePermissionService,
                                     PasswordEncoder passwordEncoder,
                                     Clock clock, com.lucidx.auth.audit.AuthAuditService audit) {
        this.audit = audit;
        this.remoteTenantService = remoteTenantService;
        this.remoteUserService = remoteUserService;
        this.remotePermissionService = remotePermissionService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("lucidx-dummy-password");
    }

    private static Map<String, Object> buildClaims(TenantInfoDTO tenant, PermissionSnapshotDTO snapshot) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put(LxConstants.CLAIM_TENANT_ID, tenant.tenantId());
        claims.put(LxConstants.CLAIM_TENANT_CODE, tenant.tenantCode());
        claims.put(LxConstants.CLAIM_ISOLATION, tenant.isolationMode());
        claims.put(LxConstants.CLAIM_PERMISSIONS, snapshot.permissions());
        claims.put(LxConstants.CLAIM_ROLES, snapshot.roles());
        claims.put(LxConstants.CLAIM_TSV, snapshot.sessionVersionOrZero());
        return claims;
    }

    private static OAuth2AuthenticationException invalidCredentials() {
        return new OAuth2AuthenticationException(new OAuth2Error(
            OAuth2ErrorCodes.INVALID_GRANT, "租户编码、用户名或密码不正确", null));
    }

    private static OAuth2AuthenticationException serviceUnavailable() {
        return new OAuth2AuthenticationException(new OAuth2Error(
            OAuth2ErrorCodes.SERVER_ERROR, "登录服务暂不可用，请稍后重试", null));
    }

    private static String mask(String value) {
        if (value == null || value.isBlank()) return "-";
        return value.length() <= 2 ? value.charAt(0) + "***" : value.charAt(0) + "***" + value.charAt(value.length() - 1);
    }

    public AuthenticatedCredential authenticate(String tenantCode, String username, String password) {
        return authenticate(tenantCode, username, tenant -> {
            UserAuthSnapshotDTO user = requireData(remoteUserService.findForAuthentication(tenantCode, username), "用户", true);
            if (!user.active() || user.passwordHash() == null || !passwordEncoder.matches(password, user.passwordHash())) {
                verifyDummy(password);
                throw invalidCredentials();
            }
            return user;
        });
    }

    public AuthenticatedCredential authenticateOidc(String tenantCode, String issuer, String subject) {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            throw invalidCredentials();
        }
        // 只把不可逆摘要写入审计；上游 subject 与 issuer 不落明文日志或事件元数据。
        String auditSubject = "oidc:" + issuer + "|" + subject;
        return authenticate(tenantCode, auditSubject, tenant -> {
            Long id = requireData(remoteUserService.resolveOidc(
                new RemoteUserService.OidcIdentity(tenant.tenantId(), issuer, subject)), "身份绑定", true);
            return requireData(remoteUserService.findById(id), "用户", true);
        });
    }

    private AuthenticatedCredential authenticate(String tenantCode, String auditSubject,
                                                 java.util.function.Function<TenantInfoDTO, UserAuthSnapshotDTO> resolveUser) {
        Long resolvedTenant = null;
        try {
            TenantInfoDTO tenant = requireData(remoteTenantService.findByCode(tenantCode), "租户", true);
            resolvedTenant = tenant.tenantId();
            if (!tenant.usable(OffsetDateTime.now(clock))) {
                throw invalidCredentials();
            }

            UserAuthSnapshotDTO user = resolveUser.apply(tenant);
            if (!user.active() || !tenant.tenantId().equals(user.tenantId())) {
                throw invalidCredentials();
            }

            PermissionSnapshotDTO snapshot = requireData(
                remotePermissionService.loadSnapshot(tenant.tenantId(), user.userId()), "权限", false);
            Map<String, Object> claims = buildClaims(tenant, snapshot);
            audit.credential(tenant.tenantId(), String.valueOf(user.userId()), tenantCode, auditSubject, true, "SUCCESS");
            return new AuthenticatedCredential(tenant, user, snapshot, claims);
        } catch (OAuth2AuthenticationException error) {
            try {
                audit.credential(resolvedTenant, null, tenantCode, auditSubject, false, "INVALID_CREDENTIALS");
            } catch (RuntimeException auditFailure) {
                throw serviceUnavailable();
            }
            throw error;
        } catch (Exception error) {
            try {
                audit.credential(resolvedTenant, null, tenantCode, auditSubject, false, "ERROR");
            } catch (RuntimeException auditFailure) {
                log.error("AUTH_AUDIT_SOURCE_FAILED errorType={}", auditFailure.getClass().getSimpleName());
            }
            log.warn("登录凭证校验失败，已失败关闭: tenantCode={}, username={}, errorType={}",
                tenantCode, mask(auditSubject), error.getClass().getSimpleName());
            throw serviceUnavailable();
        }
    }

    private <T> T requireData(R<T> result, String what, boolean missingIsInvalidCredentials) {
        if (result == null) {
            throw serviceUnavailable();
        }
        if (!result.isSuccess()) {
            if (missingIsInvalidCredentials && result.code() == ErrorCode.NOT_FOUND.getCode()) {
                throw invalidCredentials();
            }
            log.warn("登录远端契约失败: what={}, code={}", what, result.code());
            throw serviceUnavailable();
        }
        if (result.data() == null) {
            if (missingIsInvalidCredentials) {
                throw invalidCredentials();
            }
            throw serviceUnavailable();
        }
        return result.data();
    }

    private void verifyDummy(String password) {
        passwordEncoder.matches(password == null ? "" : password, dummyPasswordHash);
    }

    public record AuthenticatedCredential(
        TenantInfoDTO tenant,
        UserAuthSnapshotDTO user,
        PermissionSnapshotDTO snapshot,
        Map<String, Object> claims
    ) {
    }
}
