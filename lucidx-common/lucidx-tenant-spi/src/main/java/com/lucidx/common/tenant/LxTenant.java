package com.lucidx.common.tenant;

import java.util.Objects;

/**
 * 租户身份：请求线程内的唯一事实源，由 resource-server starter 的 TenantContextFilter
 * 从**已验签**的 JWT claims 构建，业务代码只读不写。
 *
 * @param tenantId       租户主键，必填
 * @param tenantCode     租户编码，必填，用于日志 MDC 与 Redis key 前缀
 * @param isolation      隔离模式
 * @param platformWide   平台全租户视图（只读）；必须由「租户类型 + 角色」联合判定，
 *                       只看 ROLE_ADMIN 会让代入企业的超管被误判为跨租户
 * @param actingBy       超管代入时的真实操作者；普通租户为 null
 * @param sessionVersion 租户会话版本，与 JWT 的 tsv 比对，不一致即要求重新登录
 */
public record LxTenant(
        Long tenantId,
        String tenantCode,
        IsolationMode isolation,
        boolean platformWide,
        String actingBy,
        long sessionVersion
) {

    public LxTenant {
        Objects.requireNonNull(tenantId, "tenantId 不能为空");
        Objects.requireNonNull(tenantCode, "tenantCode 不能为空");
        if (tenantCode.isBlank()) {
            throw new IllegalArgumentException("tenantCode 不能为空白");
        }
        if (isolation == null) {
            isolation = IsolationMode.ROW;
        }
    }

    /**
     * 普通租户身份（非平台视图、非代入）。
     */
    public static LxTenant of(Long tenantId, String tenantCode, IsolationMode isolation, long sessionVersion) {
        return new LxTenant(tenantId, tenantCode, isolation, false, null, sessionVersion);
    }

    /**
     * 平台全租户只读视图。
     */
    public static LxTenant platformWide(Long tenantId, String tenantCode, long sessionVersion) {
        return new LxTenant(tenantId, tenantCode, IsolationMode.ROW, true, null, sessionVersion);
    }

    /**
     * 超管代入企业：数据范围收敛到目标企业，写操作必须落到该企业。
     *
     * @param targetTenant 目标企业身份
     * @param realActor    真实操作者（平台超管）
     */
    public static LxTenant actingAs(LxTenant targetTenant, String realActor) {
        return new LxTenant(
                targetTenant.tenantId(),
                targetTenant.tenantCode(),
                targetTenant.isolation(),
                false,
                realActor,
                targetTenant.sessionVersion()
        );
    }

    /**
     * 跨租户写操作一律拒绝：平台视图是只读的，写必须收敛到具体企业。
     */
    public boolean allowsWrite() {
        return !platformWide;
    }
}
