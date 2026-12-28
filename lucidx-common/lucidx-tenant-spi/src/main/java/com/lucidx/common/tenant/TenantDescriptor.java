package com.lucidx.common.tenant;

import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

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
	@Nullable String schemaName,
	@Nullable String dsKey
) {

	private static final Pattern SCHEMA_NAME = Pattern.compile("[a-z_][a-z0-9_]{0,62}");

	private static final Pattern DATA_SOURCE_KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");

	public TenantDescriptor {
		if (tenantId == null || tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		tenantCode = requireTenantCode(tenantCode);
		if (isolation == null) {
			throw new IllegalArgumentException("isolation 不能为空");
		}
		schemaName = normalize(schemaName);
		dsKey = normalize(dsKey);
		switch (isolation) {
			case ROW -> requireAbsent(schemaName, dsKey);
			case SCHEMA -> {
				requireSchema(schemaName);
				requireAbsent(dsKey, null);
			}
			case DATASOURCE -> {
				requireDataSourceKey(dsKey);
				requireAbsent(schemaName, null);
			}
		}
	}

	public static TenantDescriptor row(Long tenantId, String tenantCode) {
		return new TenantDescriptor(tenantId, tenantCode, IsolationMode.ROW, null, null);
	}

	public boolean hasSchema() {
		return this.schemaName != null && !this.schemaName.isBlank();
	}

	public boolean hasDataSource() {
		return this.dsKey != null && !this.dsKey.isBlank();
	}

	private static String requireTenantCode(String value) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("tenantCode 不能为空");
		}
		String normalized = value.trim();
		if (normalized.length() > 64 || normalized.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("tenantCode 长度或格式无效");
		}
		return normalized;
	}

	private static @Nullable String normalize(@Nullable String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	private static void requireAbsent(@Nullable String first, @Nullable String second) {
		if (first != null || second != null) {
			throw new IllegalArgumentException("当前隔离模式不能配置物理落点");
		}
	}

	private static void requireSchema(@Nullable String value) {
		if (value == null || !SCHEMA_NAME.matcher(value).matches()) {
			throw new IllegalArgumentException("SCHEMA 隔离必须配置合法 schemaName");
		}
	}

	private static void requireDataSourceKey(@Nullable String value) {
		if (value == null || !DATA_SOURCE_KEY.matcher(value).matches()) {
			throw new IllegalArgumentException("DATASOURCE 隔离必须配置合法 dsKey");
		}
	}
}
