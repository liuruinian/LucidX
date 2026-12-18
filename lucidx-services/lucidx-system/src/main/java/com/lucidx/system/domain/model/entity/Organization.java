package com.lucidx.system.domain.model.entity;

/**
 * 租户内组织；编码与身份创建后不可变。
 */
public record Organization(Long id, String organizationCode, String organizationName,
                           Integer sortNo, String status) {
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
        return new Organization(id, organizationCode, name, sort == null ? sortNo : sort,
            nextStatus == null ? status : nextStatus);
    }

    public boolean active() {
        return "ACTIVE".equals(status);
    }
}
