package com.lucidx.system.app.service;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.OidcBindingCmd;
import com.lucidx.system.app.vo.OidcBindingVO;
import com.lucidx.system.domain.gateway.OidcBindingGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.List;

/**
 * 本地用户 OIDC 身份绑定用例。
 *
 * <p>绑定只能由当前租户管理员显式维护：每次操作都校验目标用户属于当前租户并携带显式 tenant_id；
 * 登录解析只按 tenant_id + issuer + subject 精确匹配，不做邮箱合并或自动建号。</p>
 */
@Service
public class OidcBindingService {

    private final OidcBindingGateway bindings;
    private final UserGateway users;

    public OidcBindingService(OidcBindingGateway bindings, UserGateway users) {
        this.bindings = bindings;
        this.users = users;
    }

    static String normalizeIssuer(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "issuer 不能为空");
        }
        String issuer = raw.trim();
        if (issuer.length() > 512 || issuer.chars().anyMatch(Character::isISOControl)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "issuer 格式无效");
        }
        URI uri;
        try {
            uri = URI.create(issuer);
        } catch (IllegalArgumentException error) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "issuer 格式无效");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
            || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "issuer 必须是固定 HTTPS 发行者，不能包含查询或片段");
        }
        return issuer;
    }

    static String normalizeSubject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "subject 不能为空");
        }
        String subject = raw.trim();
        if (subject.length() > 255 || subject.chars().anyMatch(Character::isISOControl)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "subject 格式无效");
        }
        return subject;
    }

    /**
     * 内部认证解析：没有租户上下文，tenantId 由 Auth 从受控租户配置解析后传入。
     */
    @Transactional(readOnly = true)
    public Long resolve(long tenantId, String issuer, String subject) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("租户主键无效");
        }
        String normalizedIssuer = normalizeIssuer(issuer);
        String normalizedSubject = normalizeSubject(subject);
        return bindings.findUserId(tenantId, normalizedIssuer, normalizedSubject).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<OidcBindingVO> list(long userId) {
        LxTenant tenant = TenantContextHolder.require();
        requireVisibleUser(tenant.tenantId(), userId);
        return bindings.listByUser(tenant.tenantId(), userId).stream()
            .map(binding -> new OidcBindingVO(binding.issuer(), binding.subject(), binding.createdAt()))
            .toList();
    }

    @Transactional
    @Audited(operation = "system:user:bind-oidc", targetType = "USER")
    public void bind(long userId, OidcBindingCmd cmd) {
        LxTenant tenant = writableTenant();
        if (cmd == null) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "企业身份绑定参数不能为空");
        }
        String issuer = normalizeIssuer(cmd.getIssuer());
        String subject = normalizeSubject(cmd.getSubject());
        requireVisibleUser(tenant.tenantId(), userId);
        bindings.insert(tenant.tenantId(), userId, issuer, subject);
    }

    @Transactional
    @Audited(operation = "system:user:unbind-oidc", targetType = "USER")
    public void unbind(long userId, String issuer, String subject) {
        LxTenant tenant = writableTenant();
        String normalizedIssuer = normalizeIssuer(issuer);
        String normalizedSubject = normalizeSubject(subject);
        requireVisibleUser(tenant.tenantId(), userId);
        if (!bindings.delete(tenant.tenantId(), userId, normalizedIssuer, normalizedSubject)) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "企业身份绑定不存在");
        }
    }

    private LxTenant writableTenant() {
        LxTenant tenant = TenantContextHolder.require();
        if (tenant.platformWide()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读，请先代入目标租户");
        }
        return tenant;
    }

    private void requireVisibleUser(long tenantId, long userId) {
        if (users.findByIdAndTenant(userId, tenantId).isEmpty()) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户");
        }
    }
}
