package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.service.UserMembershipService;
import com.lucidx.system.app.vo.UserMembershipVO;
import com.lucidx.system.domain.ability.DepartmentHierarchy;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.PostGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.UserMembership;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.TreeSet;

@Service
public class UserMembershipServiceImpl implements UserMembershipService {
    private final UserGateway users;
    private final UserMembershipGateway memberships;
    private final OrganizationGateway organizations;
    private final DepartmentGateway departments;
    private final PostGateway posts;
    private final TenantGateway tenants;

    public UserMembershipServiceImpl(UserGateway users, UserMembershipGateway memberships,
                                     OrganizationGateway organizations, DepartmentGateway departments,
                                     PostGateway posts, TenantGateway tenants) {
        this.users = users;
        this.memberships = memberships;
        this.organizations = organizations;
        this.departments = departments;
        this.posts = posts;
        this.tenants = tenants;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public UserMembershipVO detail(long userId) {
        requireUser(userId);
        UserMembership value = memberships.find(userId);
        return new UserMembershipVO(value.primaryDepartmentId(), value.departmentIds(), value.postIds());
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:user:assign-membership", targetType = "MEMBERSHIP")
    public void replace(long userId, UserMembershipCmd cmd) {
        if (TenantContextHolder.require().platformWide()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读，请先代入目标租户");
        }
        requireUser(userId);
        UserMembership target = new UserMembership(cmd.primaryDepartmentId(), cmd.departmentIds(), cmd.postIds());
        var selectedDepartments = departments.findByIds(target.departmentIds());
        var selectedPosts = posts.findByIds(target.postIds());
        if (selectedDepartments.size() != target.departmentIds().size() || selectedPosts.size() != target.postIds().size()) {
            missing("所选部门或岗位不存在或不属于当前租户");
        }
        var organizationIds = new TreeSet<Long>();
        selectedDepartments.forEach(value -> organizationIds.add(value.organizationId()));
        selectedPosts.forEach(value -> organizationIds.add(value.organizationId()));
        var locked = new HashMap<Long, Boolean>();
        // 与目录写入采用相同锁顺序：先按 ID 锁组织，再锁用户，避免循环等待。
        for (Long id : organizationIds) {
            locked.put(id, organizations.lockById(id).orElseThrow(() ->
                new ServiceException(ErrorCode.NOT_FOUND, "所属组织不存在或不属于当前租户")).active());
        }
        if (!memberships.lockUser(userId)) missing("用户已删除或不属于当前租户");
        UserMembership previous = memberships.find(userId);
        if (previous.equals(target)) return;
        if (locked.containsValue(false)) reject("所选部门或岗位所属组织已停用");

        selectedDepartments = departments.findByIds(target.departmentIds());
        selectedPosts = posts.findByIds(target.postIds());
        if (selectedDepartments.size() != target.departmentIds().size() || selectedPosts.size() != target.postIds().size()) {
            missing("所选部门或岗位已删除");
        }
        var nodes = DepartmentHierarchy.index(departments.listAll());
        var departmentOrganizations = new HashSet<Long>();
        for (var value : selectedDepartments) {
            if (!DepartmentHierarchy.activePath(value, nodes)) reject("所选部门或其上级部门已停用");
            departmentOrganizations.add(value.organizationId());
        }
        for (var value : selectedPosts) {
            if (!value.active()) reject("所选岗位已停用");
            if (!departmentOrganizations.contains(value.organizationId())) reject("岗位须属于已选择部门的组织");
        }
        memberships.replace(userId, target);
        tenants.bumpSessionVersion(TenantContextHolder.require().tenantId());
    }

    private void requireUser(long id) {
        if (users.findById(id).isEmpty()) missing("用户不存在或不属于当前租户");
    }

    private void missing(String message) {
        throw new ServiceException(ErrorCode.NOT_FOUND, message);
    }

    private void reject(String message) {
        throw new ServiceException(ErrorCode.OPERATION_REJECTED, message);
    }
}
