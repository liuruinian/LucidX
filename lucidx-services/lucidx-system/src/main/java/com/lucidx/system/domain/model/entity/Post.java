package com.lucidx.system.domain.model.entity;

/**
 * 岗位归属组织，不隐式绑定任何权限角色。
 */
public record Post(Long id, Long organizationId, String postCode, String postName,
                   Integer sortNo, String status) {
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
        return new Post(id, organizationId, postCode, name, sort == null ? sortNo : sort,
            nextStatus == null ? status : nextStatus);
    }

    public boolean active() {
        return "ACTIVE".equals(status);
    }
}
