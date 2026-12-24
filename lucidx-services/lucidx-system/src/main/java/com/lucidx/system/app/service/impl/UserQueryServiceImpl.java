package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Map;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.audit.AuditArchivePolicy;
import com.lucidx.common.audit.AuditFailurePolicy;
import com.lucidx.common.audit.AuditSensitivity;
import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.UserAssembler;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserPageVO;
import com.lucidx.system.app.vo.UserRolesVO;
import com.lucidx.system.app.vo.UserVO;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserMembershipSummary;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class UserQueryServiceImpl implements UserQueryService {

	private final UserGateway userGateway;
	private final UserMembershipGateway memberships;
	private final com.lucidx.system.app.service.UserFieldService fields;

	public UserQueryServiceImpl(UserGateway userGateway, UserMembershipGateway memberships,
			com.lucidx.system.app.service.UserFieldService fields) {
		this.fields = fields;
		this.userGateway = userGateway;
		this.memberships = memberships;
	}

	@Override
	public PageResult<UserVO> page(UserPageQuery query) {
		PageResult<UserGateway.PageItem> result = this.userGateway.managementPage(
			query.getKeyword(), query.getStatus(), query.getPageNum(), query.getPageSize(),
			query.getOrderBy(), query.getOrderDirection());
		Map<Long, UserMembershipSummary> summaries = this.memberships.summaries(result.records()
				.stream().map(UserGateway.PageItem::id).toList());
		List<UserVO> records = result.records().stream().map(UserAssembler::toVO).toList();
		Map<String, FieldAccess> metadata = this.fields.readMetadata();
		records.forEach(value -> {
			applyMembership(value, summaries.getOrDefault(value.getId(), UserMembershipSummary.empty()));
			this.fields.project(value, metadata);
		});
		return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public UserPageVO managementPage(UserPageQuery query) {
		PageResult<UserVO> result = page(query);
		boolean readOnly = TenantContextHolder.require().platformWide();
		UserGateway.Quota quota = readOnly ? null : this.userGateway.accountQuota(false);
		return new UserPageVO(result.records(), result.total(), result.pageNum(), result.pageSize(), readOnly,
				quota == null ? null : quota.used(), quota == null ? null : quota.maximum());
	}

	@Override
	@Audited(operation = "system:user:role-bindings", targetType = "USER",
		sensitivity = AuditSensitivity.SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_OPEN,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public UserRolesVO roleBindings(long userId) {
		List<UserRolesVO.Item> roles = this.userGateway.assignedRoles(userId).stream()
			.map(role -> new UserRolesVO.Item(role.id(), role.roleCode(), role.roleName(), role.status()))
			.toList();
		return new UserRolesVO(userId, TenantContextHolder.require().platformWide(), roles);
	}

	@Override
	@Audited(operation = "system:user:detail", targetType = "USER",
		sensitivity = AuditSensitivity.SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_OPEN,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public UserVO detail(long userId) {
		UserVO vo = UserAssembler.toVO(require(userId));
		vo.setRoleIds(this.userGateway.findRoleIds(userId));
		applyMembership(vo, this.memberships.summaries(List.of(userId)).getOrDefault(userId,
				UserMembershipSummary.empty()));
		this.fields.project(vo, this.fields.readMetadata());
		return vo;
	}

	@Override
	public UserAuthSnapshotDTO snapshotForAuthentication(String tenantCode, String username) {
		// 企业编码错与密码错必须区分：这里返回 1002，让 auth 能给出"企业不存在"的提示
		return this.userGateway.findAuthByTenantCode(tenantCode, username)
			.map(UserAssembler::toAuthSnapshot)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
				"用户不存在: " + tenantCode + "/" + username));
	}

	@Override
	public UserAuthSnapshotDTO snapshotById(long userId) {
		return this.userGateway.findAuthById(userId)
			.map(UserAssembler::toAuthSnapshot)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
	}

	@Override
	public long userSessionVersion(long userId) {
		return this.userGateway.userSessionVersion(userId);
	}

	private void applyMembership(UserVO vo, UserMembershipSummary summary) {
		vo.setPrimaryDepartmentId(summary.primaryDepartmentId());
		vo.setPrimaryDepartmentName(summary.primaryDepartmentName());
		vo.setPostNames(summary.postNames());
	}

	private User require(long userId) {
		return this.userGateway.findById(userId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
	}
}
