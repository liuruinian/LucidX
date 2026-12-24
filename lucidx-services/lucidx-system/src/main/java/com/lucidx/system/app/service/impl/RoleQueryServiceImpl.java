package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Set;

import com.lucidx.common.audit.AuditArchivePolicy;
import com.lucidx.common.audit.AuditFailurePolicy;
import com.lucidx.common.audit.AuditSensitivity;
import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.RoleAssembler;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.service.support.RoleGrantPolicy;
import com.lucidx.system.app.vo.RoleGrantVO;
import com.lucidx.system.app.vo.RoleVO;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleDataScope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class RoleQueryServiceImpl implements RoleQueryService {

	private final RoleGateway roleGateway;
	private final RoleDataScopeGateway dataScopes;
	private final RoleGrantPolicy grants;

	public RoleQueryServiceImpl(RoleGateway roleGateway, RoleDataScopeGateway dataScopes,
			RoleGrantPolicy grants) {
		this.roleGateway = roleGateway;
		this.dataScopes = dataScopes;
		this.grants = grants;
	}

	@Override
	@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
	public PageResult<RoleVO> page(RolePageQuery query) {
		PageResult<RoleGateway.PageItem> result = this.roleGateway.pageWithTenant(
			query.getKeyword(), query.getStatus(), query.getPageNum(), query.getPageSize(),
			query.getOrderBy(), query.getOrderDirection());
		boolean readOnly = TenantContextHolder.require().platformWide();
		List<RoleVO> records = result.records().stream().map(item -> {
			RoleVO role = RoleAssembler.toVO(item.role());
			role.setTenantCode(item.tenantCode());
			role.setTenantName(item.tenantName());
			role.setReadOnly(readOnly);
			return role;
		}).toList();
		return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public RoleVO detail(long roleId) {
		RoleVO vo = RoleAssembler.toVO(require(roleId));
		vo.setResourceIds(List.copyOf(this.roleGateway.findResourceIds(roleId)));
		RoleDataScope scope = this.dataScopes.find(roleId);
		vo.setScopeOrganizationIds(scope.organizationIds());
		vo.setScopeDepartmentIds(scope.departmentIds());
		return vo;
	}

	@Override
	@Transactional
	@Audited(operation = "system:role:grant-view", targetType = "ROLE",
		sensitivity = AuditSensitivity.HIGHLY_SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_CLOSED,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public RoleGrantVO grantView(long roleId) {
		return this.grants.view(roleId, resourceIds(roleId));
	}

	@Override
	public Set<Long> resourceIds(long roleId) {
		require(roleId);
		return this.roleGateway.findResourceIds(roleId);
	}

	private Role require(long roleId) {
		return this.roleGateway.findById(roleId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "角色不存在: " + roleId));
	}
}
