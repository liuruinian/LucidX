package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;

/**
 * 租户内组织；编码与身份创建后不可变。
 */
public record Organization(Long id, String organizationCode, String organizationName,
							Integer sortNo, String status, OffsetDateTime updatedAt) {
	public Organization(Long id, String organizationCode, String organizationName, Integer sortNo,
					String status) {
		this(id, organizationCode, organizationName, sortNo, status, null);
	}
	public Organization {
		id = OrganizationRules.id(id);
		organizationCode = OrganizationRules.code(organizationCode);
		organizationName = OrganizationRules.name(organizationName);
		sortNo = OrganizationRules.sort(sortNo);
		status = OrganizationRules.status(status);
	}

	public static Organization create(Long id, String code, String name, Integer sortNo) {
		return new Organization(id, code, name, sortNo, "ACTIVE");
	}

	public Organization update(String name, Integer sort, String nextStatus) {
		return new Organization(this.id, this.organizationCode, name, sort == null ? this.sortNo : sort,
			nextStatus == null ? this.status : nextStatus, this.updatedAt);
	}

	public boolean active() {
		return "ACTIVE".equals(this.status);
	}

	public String revision() {
		return this.updatedAt == null ? null : this.updatedAt.toString();
	}
}
