package com.lucidx.common.security.tenant;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Locale;

/**
 * 仅基于 JWT claims 的租户解析（v0.1 默认实现）。
 *
 * <p>三种身份模式的判定（设计 2.3）：</p>
 * <ol>
 *   <li><b>平台全租户视图</b>：平台租户 + {@code ROLE_ADMIN} + 未带目标租户头 → {@code platformWide=true}，
 *       只读。</li>
 *   <li><b>超管代入</b>：平台租户 + {@code ROLE_ADMIN} + 带目标租户头 → 需要目标租户的编码/隔离模式，
 *       claims 里没有这些信息，因此默认实现<b>显式拒绝</b>，由 S3 的 DB 版 resolver 接管。</li>
 *   <li><b>企业自身</b>：普通租户 → 仅本租户。</li>
 * </ol>
 *
 * <p>平台判定必须同时看「租户类型 + 角色」：只看 {@code ROLE_ADMIN} 会让代入企业的租户管理员
 * 被误当作跨租户，写操作直接逃逸租户边界。</p>
 */
public class ClaimBasedTenantResolver implements LxTenantResolver {

    private final LxSecurityProperties properties;

    public ClaimBasedTenantResolver(LxSecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public LxTenant resolve(JwtAuthenticationToken authentication, String targetTenantHeader) {
        Jwt jwt = authentication.getToken();
        Long tenantId = readLong(jwt, properties.getTenantIdClaim());
        String tenantCode = jwt.getClaimAsString(properties.getTenantCodeClaim());
        if (tenantId == null || tenantCode == null || tenantCode.isBlank()) {
            return null;
        }

        IsolationMode isolation = IsolationMode.fromCode(jwt.getClaimAsString(properties.getIsolationClaim()));
        long sessionVersion = readLongOrDefault(jwt, properties.getSessionVersionClaim());
        List<String> roles = readStringList(jwt, properties.getRolesClaim());

        boolean actingOnPlatformTenant = LxConstants.PLATFORM_TENANT_CODE.equalsIgnoreCase(tenantCode);
        boolean platformAdmin = actingOnPlatformTenant && hasPlatformAdminRole(roles);
        boolean hasTargetHeader = targetTenantHeader != null && !targetTenantHeader.isBlank();

        if (platformAdmin && hasTargetHeader) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "超管代入企业需要解析目标租户信息，请提供基于租户表的 LxTenantResolver 实现（lucidx-system）");
        }
        if (platformAdmin) {
            return LxTenant.platformWide(tenantId, tenantCode, sessionVersion);
        }

        String actingBy = jwt.getClaimAsString(properties.getActingByClaim());
        if (actingBy != null && !actingBy.isBlank()) {
            return new LxTenant(tenantId, tenantCode, isolation, false, actingBy, sessionVersion);
        }
        return LxTenant.of(tenantId, tenantCode, isolation, sessionVersion);
    }

    private boolean hasPlatformAdminRole(List<String> roles) {
        String platformAdmin = stripRolePrefix(LxConstants.ROLE_PLATFORM_ADMIN);
        return roles.stream()
                .map(ClaimBasedTenantResolver::stripRolePrefix)
                .anyMatch(role -> role.equalsIgnoreCase(platformAdmin));
    }

    private static String stripRolePrefix(String role) {
        if (role == null) {
            return "";
        }
        return role.regionMatches(true, 0, "ROLE_", 0, 5) ? role.substring(5) : role;
    }

    private Long readLong(Jwt jwt, String claimName) {
        Object value = jwt.getClaim(claimName);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private long readLongOrDefault(Jwt jwt, String claimName) {
        Long value = readLong(jwt, claimName);
        return value == null ? 0L : value;
    }

    private List<String> readStringList(Jwt jwt, String claimName) {
        List<String> values = jwt.getClaimAsStringList(claimName);
        return values == null ? List.of() : values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .toList();
    }
}
