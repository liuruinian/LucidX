package com.lucidx.system.app.service.impl;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserMembershipService;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.ProvisionedTenant;

/** 仅在完成平台鉴权并切换到新建企业后执行，不能为既有租户重新初始化。 */
@Component
@ConditionalOnProperty(name = "lucidx.provisioning.enabled", havingValue = "true")
class TenantBootstrap {
    private final OrganizationCommandService organizations;

    private final UserCommandService users;

    private final RoleCommandService roles;

    private final UserMembershipService memberships;

    private final RoleGateway grants;

    private final NoticePublisher notifications;

    TenantBootstrap(
        OrganizationCommandService organizations,
        UserCommandService users,
        RoleCommandService roles,
        UserMembershipService memberships,
        RoleGateway grants,
        NoticePublisher notifications
    ) {
        this.organizations = organizations;
        this.users = users;
        this.roles = roles;
        this.memberships = memberships;
        this.grants = grants;
        this.notifications = notifications;
    }

    ProvisionedTenant initialize(ProvisionTenantCmd command, Set<Long> packageGrants) {
        long tenant = TenantContextHolder.tenantId();
        var organization = new OrganizationCreateCmd("ROOT", command.organizationName(), 0);
        long organizationId = organizations.createOrganization(organization);
        var department = new DepartmentCreateCmd(organizationId, 0L, "ADMIN", "管理部", 0);
        long departmentId = organizations.createDepartment(department);

        long userId = administrator(command);
        memberships.replace(userId, new UserMembershipCmd(departmentId, List.of(departmentId), List.of()));
        long roleId = administratorRole(packageGrants);
        var assignment = new UserRoleCmd();
        assignment.setRoleIds(List.of(roleId));
        users.bindRoles(userId, assignment);

        notifications.enqueue(Notice.inbox(UUID.randomUUID(), tenant, userId, "租户已开通", "组织和管理员账号已就绪，请登录后修改初始密码。"));
        return new ProvisionedTenant(tenant, organizationId, departmentId, userId, roleId, command.packageId());
    }

    private long administrator(ProvisionTenantCmd command) {
        var user = new UserCreateCmd();
        user.setUsername(command.username());
        user.setPassword(command.password());
        user.setNickname("企业管理员");
        return users.create(user);
    }

    private long administratorRole(Set<Long> packageGrants) {
        var role = new RoleCreateCmd();
        role.setRoleCode("ROLE_TENANT_ADMIN");
        role.setRoleName("企业管理员");
        role.setDataScope("ALL");
        long id = roles.create(role);

        // 套餐是显式资源快照。普通角色授权会展开后代，扩容后可能激活本次并未授予的权限。
        grants.replaceResources(id, packageGrants);
        return id;
    }
}
