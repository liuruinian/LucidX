package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Set;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.RoleAssembler;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleDataScopeService;
import com.lucidx.system.app.service.support.RoleGrantPolicy;
import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Role;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色写用例实现：授权采用「写时展开」（设计 2.6）。
 */
@Service
public class RoleCommandServiceImpl implements RoleCommandService {

	private static final Logger log = LoggerFactory.getLogger(RoleCommandServiceImpl.class);

	private final RoleDataScopeService dataScopes;
	private final RoleGateway roleGateway;
	private final TenantGateway tenantGateway;
	private final RoleGrantPolicy grants;

	public RoleCommandServiceImpl(RoleGateway roleGateway, TenantGateway tenantGateway,
			RoleGrantPolicy grants, RoleDataScopeService dataScopes) {
		this.dataScopes = dataScopes;
		this.roleGateway = roleGateway;
		this.tenantGateway = tenantGateway;
		this.grants = grants;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:role:create", targetType = "ROLE", fromResult = true)
	public long create(RoleCreateCmd cmd) {
		writable();
		// 与租户删除串行，避免已通过鉴权的延迟请求向不存在的企业写入角色。
		this.tenantGateway.lockPermissions(TenantContextHolder.require().tenantId());
		if (this.roleGateway.existsByCode(cmd.getRoleCode())) {
			throw new ServiceException(ErrorCode.CONFLICT, "角色编码已存在: " + cmd.getRoleCode());
		}
		Role role = Role.create(IdGenerator.nextId(), cmd.getRoleCode(), cmd.getRoleName(),
			cmd.getDataScope());
		this.roleGateway.insert(role);
		this.dataScopes.save(role, cmd.getScopeOrganizationIds(), cmd.getScopeDepartmentIds());
		return role.getId();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:role:update", targetType = "ROLE")
	public void update(RoleUpdateCmd cmd) {
		writable();
		this.dataScopes.lock(cmd.getId());
		Role old = require(cmd.getId());
		Role role = old.updateProfile(cmd.getRoleName(), cmd.getDataScope() == null ? old
				.getDataScope() : cmd.getDataScope());
		if (cmd.getStatus() != null) {
			role = role.changeStatus(cmd.getStatus());
		}
		boolean scopeChanged = false;
		if (!"CUSTOM".equals(role.getDataScope()) || cmd.getScopeOrganizationIds() != null
				|| cmd.getScopeDepartmentIds() != null) {
			scopeChanged = this.dataScopes.save(role, cmd.getScopeOrganizationIds(), cmd.getScopeDepartmentIds());
		}
		if (!old.getRoleName().equals(role.getRoleName()) || !old.getDataScope().equals(role.getDataScope())
			|| !old.getStatus().equals(role.getStatus())) {
				this.roleGateway.update(role);
			}
		if (!old.getDataScope().equals(role.getDataScope()) || !old.getStatus().equals(role.getStatus())
				|| scopeChanged) {
			this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
		}
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:role:delete", targetType = "ROLE")
	public void delete(long roleId) {
		writable();
		this.dataScopes.lock(roleId);
		require(roleId).checkDeletable();
		this.roleGateway.deleteById(roleId);
		// 角色没了，权限必然发生变化：递增会话版本让旧令牌失效
		this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:role:assign", targetType = "ROLE", countResult = true)
	public int assignResources(long roleId, List<Long> selectedIds) {
		return save(roleId, selectedIds, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:role:assign", targetType = "ROLE", countResult = true)
	public int assignSnapshot(long roleId, List<Long> selectedIds, List<Long> expectedIds) {
		return save(roleId, selectedIds, expectedIds);
	}

	private int save(long roleId, List<Long> selectedIds, @Nullable List<Long> expectedIds) {
		writable();
		this.dataScopes.lock(roleId);
		require(roleId);
		this.tenantGateway.lockPermissions(TenantContextHolder.require().tenantId());
		Set<Long> existing = this.roleGateway.findResourceIds(roleId);
		Set<Long> target = this.grants.resolve(selectedIds, expectedIds, existing);
		if (existing.equals(target)) {
			return target.size();
		}
		this.roleGateway.replaceResources(roleId, target);
		this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
		log.info("角色授权完成 roleId={}, selected={}, total={}", roleId, selectedIds.size(), target.size());
		return target.size();
	}

	@Override
	@Transactional(readOnly = true)
	public RoleDiffVO previewResources(long roleId, List<Long> selectedIds) {
		return preview(roleId, selectedIds, null);
	}

	@Override
	@Transactional(readOnly = true)
	public RoleDiffVO previewSnapshot(long roleId, List<Long> selectedIds, List<Long> expectedIds) {
		return preview(roleId, selectedIds, expectedIds);
	}

	private RoleDiffVO preview(long roleId, List<Long> selectedIds, @Nullable List<Long> expectedIds) {
		require(roleId);
		Set<Long> existing = this.roleGateway.findResourceIds(roleId);
		return RoleAssembler.toDiff(existing, this.grants.resolve(selectedIds, expectedIds, existing));
	}

	private void writable() {
		if (TenantContextHolder.require().platformWide()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读，请先代入目标租户");
		}
	}

	private Role require(long roleId) {
		return this.roleGateway.findById(roleId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "角色不存在: " + roleId));
	}
}
