package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.RoleAssembler;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.service.ResourceTreeExpander;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 角色写用例实现：授权采用「写时展开」（设计 2.6）。
 */
@Service
public class RoleCommandServiceImpl implements RoleCommandService {

    /**
     * G2 风险闸门：单角色展开后行数上限，超过即认为树形设计出了问题
     */
    static final int MAX_RESOURCES_PER_ROLE = 2000;

    private static final Logger log = LoggerFactory.getLogger(RoleCommandServiceImpl.class);

    private final com.lucidx.system.app.service.RoleDataScopeService dataScopes;
    private final RoleGateway roleGateway;
    private final TenantGateway tenantGateway;
    private final com.lucidx.system.domain.gateway.ResourceGateway resourceGateway;

    public RoleCommandServiceImpl(RoleGateway roleGateway, TenantGateway tenantGateway,
                                  com.lucidx.system.domain.gateway.ResourceGateway resourceGateway,
                                  com.lucidx.system.app.service.RoleDataScopeService dataScopes) {
        this.dataScopes = dataScopes;
        this.roleGateway = roleGateway;
        this.tenantGateway = tenantGateway;
        this.resourceGateway = resourceGateway;
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:role:create", targetType = "ROLE", fromResult = true)
    public long create(RoleCreateCmd cmd) {
        if (roleGateway.existsByCode(cmd.getRoleCode())) {
            throw new ServiceException(ErrorCode.CONFLICT, "角色编码已存在: " + cmd.getRoleCode());
        }
        Role role = Role.create(IdGenerator.nextId(), cmd.getRoleCode(), cmd.getRoleName(),
            cmd.getDataScope());
        writable();
        roleGateway.insert(role);
        dataScopes.save(role, cmd.getScopeOrganizationIds(), cmd.getScopeDepartmentIds());
        return role.getId();
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:role:update", targetType = "ROLE")
    public void update(RoleUpdateCmd cmd) {
        writable();
        dataScopes.lock(cmd.getId());
        Role old = require(cmd.getId());
        Role role = old.updateProfile(cmd.getRoleName(), cmd.getDataScope() == null ? old.getDataScope() : cmd.getDataScope());
        if (cmd.getStatus() != null) {
            role = role.changeStatus(cmd.getStatus());
        }
        boolean scopeChanged = false;
        if (!"CUSTOM".equals(role.getDataScope()) || cmd.getScopeOrganizationIds() != null || cmd.getScopeDepartmentIds() != null) {
            scopeChanged = dataScopes.save(role, cmd.getScopeOrganizationIds(), cmd.getScopeDepartmentIds());
        }
        if (!old.getRoleName().equals(role.getRoleName()) || !old.getDataScope().equals(role.getDataScope())
            || !old.getStatus().equals(role.getStatus())) roleGateway.update(role);
        if (!old.getDataScope().equals(role.getDataScope()) || !old.getStatus().equals(role.getStatus()) || scopeChanged) {
            tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
        }
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:role:delete", targetType = "ROLE")
    public void delete(long roleId) {
        writable();
        dataScopes.lock(roleId);
        require(roleId).checkDeletable();
        roleGateway.deleteById(roleId);
        // 角色没了，权限必然发生变化：递增会话版本让旧令牌失效
        tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:role:assign", targetType = "ROLE", countResult = true)
    public int assignResources(long roleId, List<Long> selectedIds) {
        writable();
        dataScopes.lock(roleId);
        require(roleId);
        Set<Long> expanded = expand(selectedIds);
        Set<Long> existing = roleGateway.findResourceIds(roleId);
        if (existing.equals(expanded)) {
            // 幂等：重复提交同一份授权不应把在线用户踢下线
            return expanded.size();
        }
        roleGateway.replaceResources(roleId, expanded);
        tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
        log.info("角色授权完成 roleId={}, selected={}, expanded={}", roleId,
            selectedIds == null ? 0 : selectedIds.size(), expanded.size());
        return expanded.size();
    }

    @Override
    public RoleDiffVO previewResources(long roleId, List<Long> selectedIds) {
        require(roleId);
        return RoleAssembler.toDiff(roleGateway.findResourceIds(roleId), expand(selectedIds));
    }

    /**
     * 展开勾选节点为「自身 + 全部子孙」。
     *
     * <p>G2 闸门：单角色展开后超过 {@value #MAX_RESOURCES_PER_ROLE} 行说明授权粒度或树形设计要重审，
     * 这里直接失败而不是默默写入几万行——关系表膨胀后每次鉴权都要扫全量快照。</p>
     */
    private Set<Long> expand(List<Long> selectedIds) {
        Set<Long> expanded = ResourceTreeExpander.expand(resourceGateway.findAll(), selectedIds);
        if (expanded.size() > MAX_RESOURCES_PER_ROLE) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                "单角色授权资源数超过上限 " + MAX_RESOURCES_PER_ROLE + "，请检查资源树粒度");
        }
        return expanded;
    }

    private void writable() {
        if (TenantContextHolder.require().platformWide()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读，请先代入目标租户");
        }
    }

    private Role require(long roleId) {
        return roleGateway.findById(roleId)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "角色不存在: " + roleId));
    }
}
