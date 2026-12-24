package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;

/**
 * 岗位归属组织，不隐式绑定任何权限角色。
 */
public record Post(Long id, Long organizationId, String postCode, String postName,
					Integer sortNo, String status, OffsetDateTime updatedAt) {
	public Post(Long id, Long organizationId, String postCode, String postName, Integer sortNo,
				String status) {
		this(id, organizationId, postCode, postName, sortNo, status, null);
	}
	public Post {
		id = OrganizationRules.id(id);
		organizationId = OrganizationRules.id(organizationId);
		postCode = OrganizationRules.code(postCode);
		postName = OrganizationRules.name(postName);
		sortNo = OrganizationRules.sort(sortNo);
		status = OrganizationRules.status(status);
	}

	public static Post create(Long id, Long organizationId, String code, String name, Integer sortNo) {
		return new Post(id, organizationId, code, name, sortNo, "ACTIVE");
	}

	public Post update(String name, Integer sort, String nextStatus) {
		return new Post(this.id, this.organizationId, this.postCode, name, sort == null ? this.sortNo : sort,
				nextStatus == null ? this.status : nextStatus, this.updatedAt);
	}

	public boolean active() {
		return "ACTIVE".equals(this.status);
	}

	public String revision() {
		return this.updatedAt == null ? null : this.updatedAt.toString();
	}
}
