package com.lucidx.api.system.dto;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantDescriptor;

import java.time.OffsetDateTime;

/**
 * 租户认证快照：lucidx-auth 签发 JWT 前需要的全部租户信息。
 *
 * <p>为什么不直接复用 {@link TenantDescriptor}：后者只描述「数据放在哪里」，
 * 而签发令牌还要判断状态、有效期与会话版本。拆开是为了让隔离 SPI 不被认证语义污染。</p>
 *
 * @param tenantId       租户主键
 * @param tenantCode     租户编码，写入 JWT 的 {@code tenant_code}
 * @param tenantName     租户名称，登录页与导航展示
 * @param tenantType     PLATFORM / ENTERPRISE
 * @param isolationMode  ROW / SCHEMA / DATASOURCE，解析失败由调用方按租户停用处理
 * @param schemaName     SCHEMA 模式下的 schema 名
 * @param dsKey          DATASOURCE 模式下的数据源 key
 * @param status         ACTIVE / DISABLED
 * @param expireAt       到期时间，null 表示永不过期
 * @param sessionVersion 会话版本，写入 JWT 的 {@code tsv}
 */
public record TenantInfoDTO(
        Long tenantId,
        String tenantCode,
        String tenantName,
        String tenantType,
        String isolationMode,
        String schemaName,
        String dsKey,
        String status,
        OffsetDateTime expireAt,
        Long sessionVersion
) {

    /** 平台租户：唯一允许出现跨租户只读视图的租户类型 */
    public boolean platform() {
        return "PLATFORM".equalsIgnoreCase(tenantType);
    }

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equalsIgnoreCase(status);
    }

    public boolean expired(OffsetDateTime now) {
        return expireAt != null && !expireAt.isAfter(now);
    }

    /** 能否签发令牌：状态生效且未过期，两者缺一不可 */
    public boolean usable(OffsetDateTime now) {
        return active() && !expired(now);
    }

    /** 会话版本缺失时按 0 处理，避免历史数据导致所有令牌被判为失效 */
    public long sessionVersionOrZero() {
        return sessionVersion == null ? 0L : sessionVersion;
    }

    public TenantDescriptor toDescriptor() {
        return new TenantDescriptor(tenantId, tenantCode,
                IsolationMode.fromCode(isolationMode), schemaName, dsKey);
    }
}
