package com.lucidx.common.tenant;

/**
 * 隔离策略的输入：租户在物理层的落点信息。
 *
 * <p>与 {@link LxTenant} 的区别：{@code LxTenant} 是「这次请求以谁的身份执行」，
 * {@code TenantDescriptor} 是「这个租户的数据放在哪里」。两者不要合并——
 * 超管代入时身份变了但落点不变。</p>
 *
 * @param tenantId   租户主键
 * @param tenantCode 租户编码
 * @param isolation  隔离模式
 * @param schemaName SCHEMA 模式下的 schema 名，其余模式为 null
 * @param dsKey      DATASOURCE 模式下的数据源 key，其余模式为 null
 */
public record TenantDescriptor(
        Long tenantId,
        String tenantCode,
        IsolationMode isolation,
        String schemaName,
        String dsKey
) {

    public static TenantDescriptor row(Long tenantId, String tenantCode) {
        return new TenantDescriptor(tenantId, tenantCode, IsolationMode.ROW, null, null);
    }

    public boolean hasSchema() {
        return schemaName != null && !schemaName.isBlank();
    }

    public boolean hasDataSource() {
        return dsKey != null && !dsKey.isBlank();
    }
}
