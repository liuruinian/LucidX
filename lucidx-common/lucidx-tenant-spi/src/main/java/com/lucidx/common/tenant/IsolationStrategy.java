package com.lucidx.common.tenant;

import org.jspecify.annotations.Nullable;

/**
 * 租户隔离策略 SPI。
 *
 * <p>v0.1 只提供 {@link IsolationMode#ROW} 实现；新增 SCHEMA / DATASOURCE 实现时不改调用方，
 * 只在 orm starter 里按 mode 选中实现即可。</p>
 */
public interface IsolationStrategy {

	/**
	 * 本策略负责的隔离模式。
	 */
	IsolationMode mode();

	/**
	 * 请求进入时绑定租户物理落点（切 schema / 选数据源），实现必须幂等。
	 */
	void bind(TenantDescriptor tenant);

	/**
	 * 请求结束时清理绑定，实现必须容忍未 bind 的调用（异常路径一定会走到）。
	 */
	void clear();

	/**
	 * SCHEMA 模式下的 schema 名；非 SCHEMA 模式返回 null。
	 */
	@Nullable String resolveSchema(TenantDescriptor tenant);

	/**
	 * DATASOURCE 模式下的数据源 key；非 DATASOURCE 模式返回 null。
	 */
	@Nullable String resolveDataSourceKey(TenantDescriptor tenant);
}
