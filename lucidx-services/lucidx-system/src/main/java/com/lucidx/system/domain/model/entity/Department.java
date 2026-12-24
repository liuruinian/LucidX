package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;

/**
 * 同组织部门树节点，根部门 parentId 为 0。
 */
public record Department(Long id, Long organizationId, Long parentId, String departmentCode,
						String departmentName, Integer sortNo, String status, OffsetDateTime updatedAt) {
	public Department(Long id, Long organizationId, Long parentId, String departmentCode,
					String departmentName, Integer sortNo, String status) {
		this(id, organizationId, parentId, departmentCode, departmentName, sortNo, status, null);
	}
	public Department {
		id = OrganizationRules.id(id);
		organizationId = OrganizationRules.id(organizationId);
		parentId = parentId == null ? 0L : parentId;
		if (parentId < 0 || parentId.equals(id)) {
			OrganizationRules.fail("上级部门无效或指向自身");
		}
		departmentCode = OrganizationRules.code(departmentCode);
		departmentName = OrganizationRules.name(departmentName);
		sortNo = OrganizationRules.sort(sortNo);
		status = OrganizationRules.status(status);
	}

	public static Department create(Long id, Long organizationId, Long parentId, String code,
			String name, Integer sortNo) {
		return new Department(id, organizationId, parentId, code, name, sortNo, "ACTIVE");
	}

	public Department update(Long parent, String name, Integer sort, String nextStatus) {
		return new Department(this.id, this.organizationId, parent, this.departmentCode, name,
				sort == null ? this.sortNo : sort, nextStatus == null ? this.status : nextStatus, this.updatedAt);
	}

	public boolean active() {
		return "ACTIVE".equals(this.status);
	}

	public String revision() {
		return this.updatedAt == null ? null : this.updatedAt.toString();
	}
}
