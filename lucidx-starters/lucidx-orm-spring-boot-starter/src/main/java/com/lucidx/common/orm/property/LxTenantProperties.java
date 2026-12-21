package com.lucidx.common.orm.property;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 租户行级隔离配置，前缀 {@code lucidx.tenant}。
 *
 * <p>{@code ignore-tables} 是「不含 tenant_id 的表」白名单：全局字典、资源树、角色-资源关系等。
 * 新增表必须二选一——要么带 {@code tenant_id}，要么进这个清单，否则租户拦截器会拼出不存在的列。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.tenant")
public class LxTenantProperties {

	/**
	 * 租户过滤列名
	 */
	@NotBlank
	@Pattern(regexp = "[A-Za-z_][A-Za-z0-9_]*")
	private String tenantIdColumn = "tenant_id";

	/**
	 * 不含 tenant_id 的全局表，比较时忽略大小写、库名前缀与引号
	 */
	private List<@Pattern(regexp = "[A-Za-z_][A-Za-z0-9_]*") String> ignoreTables = List.of();

	public String getTenantIdColumn() {
		return this.tenantIdColumn;
	}

	public void setTenantIdColumn(String tenantIdColumn) {
		this.tenantIdColumn = tenantIdColumn;
	}

	public List<String> getIgnoreTables() {
		return this.ignoreTables;
	}

	public void setIgnoreTables(@Nullable List<String> ignoreTables) {
		this.ignoreTables = ignoreTables == null ? List.of() : List.copyOf(ignoreTables);
	}
}
