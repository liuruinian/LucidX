package com.lucidx.system.app.service.impl;

import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.event.TenantAccessChangedEvent;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.support.TenantManagementChecks;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Tenant;
import org.jspecify.annotations.Nullable;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户写用例实现。
 *
 * <p>事务边界在这一层：领域对象只做内存校验与状态转换，不感知事务；
 * 仓储实现只管单表单次 SQL。</p>
 */
@Service
public class TenantCommandServiceImpl implements TenantCommandService {

	private final TenantGateway tenantGateway;
	private final ApplicationEventPublisher eventPublisher;
	private final TenantManagementChecks checks;

	public TenantCommandServiceImpl(TenantGateway tenantGateway, ApplicationEventPublisher eventPublisher,
			TenantManagementChecks checks) {
		this.tenantGateway = tenantGateway;
		this.eventPublisher = eventPublisher;
		this.checks = checks;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:create", targetType = "TENANT",
			fromResult = true, tenantFromTarget = true)
	public long create(TenantCreateCmd cmd) {
		// 先查一次只是为了给出友好的重复提示；真正的唯一性由库里的部分唯一索引保证
		if (this.tenantGateway.existsByCode(cmd.getTenantCode())) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户编码已存在: " + cmd.getTenantCode());
		}
		Tenant tenant = Tenant.create(
			IdGenerator.nextId(),
			cmd.getTenantCode(),
			cmd.getTenantName(),
			cmd.getTenantType(),
			cmd.getIsolationMode(),
			cmd.getSchemaName(),
			cmd.getDsKey(),
			cmd.getExpireAt(),
			cmd.getMaxUsers(),
			cmd.getContactPerson(),
			cmd.getContactPhone(),
			cmd.getBoundDomain());
		this.tenantGateway.insert(tenant);
		return tenant.getId();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:update", targetType = "TENANT", tenantFromTarget = true)
	public void update(TenantUpdateCmd cmd) {
		this.tenantGateway.lockPermissions(cmd.getId());
		Tenant tenant = require(cmd.getId());
		TenantGateway.Usage usage = this.checks.usage(cmd.getId(), cmd.getExpectedRevision());
		if (cmd.getMaxUsers() != null && cmd.getMaxUsers() < usage.usedAccounts()
				&& !cmd.getMaxUsers().equals(tenant.getMaxUsers())) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"新额度不能低于现有 " + usage.usedAccounts() + " 个账号，停用账号也计入用量");
		}
		if (cmd.getTenantName() != null && !cmd.getTenantName().isBlank()) {
			tenant = tenant.rename(cmd.getTenantName());
		}
		// 有效期与人数上限按「整体覆盖」处理：null 表示清空限制，而不是"不修改"
		tenant = tenant.limit(cmd.getExpireAt(), cmd.getMaxUsers());
		tenant = tenant.updateContact(cmd.getContactPerson(), cmd.getContactPhone(), cmd.getBoundDomain());
		this.tenantGateway.update(tenant);
		this.eventPublisher.publishEvent(new TenantAccessChangedEvent(tenant.getId()));
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:status", targetType = "TENANT", tenantFromTarget = true)
	public void changeStatus(TenantStatusCmd cmd) {
		this.tenantGateway.lockPermissions(cmd.getId());
		Tenant tenant = require(cmd.getId());
		Tenant changed = tenant.changeStatus(cmd.getStatus());
		if (changed == tenant) {
			// 幂等：目标状态与当前一致，不递增版本，避免把在线用户无故踢下线
			return;
		}
		if (cmd.getExpectedRevision() != null) {
			this.checks.usage(cmd.getId(), cmd.getExpectedRevision());
		}
		this.tenantGateway.update(changed, tenant.getSessionVersion());
		this.eventPublisher.publishEvent(new TenantAccessChangedEvent(changed.getId()));
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:delete", targetType = "TENANT", tenantFromTarget = true)
	public void delete(long tenantId) {
		deleteChecked(tenantId, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:delete", targetType = "TENANT", tenantFromTarget = true)
	public void delete(long tenantId, @Nullable String expectedRevision) {
		deleteChecked(tenantId, expectedRevision);
	}

	private void deleteChecked(long tenantId, @Nullable String expectedRevision) {
		this.tenantGateway.lockPermissions(tenantId);
		Tenant tenant = require(tenantId);
		tenant.checkDeletable();
		if (expectedRevision != null) {
			this.checks.usage(tenantId, expectedRevision);
		}
		List<String> blockers = this.checks.blockers(tenant);
		if (!blockers.isEmpty()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "无法删除租户。" + String.join("。", blockers));
		}
		this.tenantGateway.deleteById(tenantId);
		this.eventPublisher.publishEvent(new TenantAccessChangedEvent(tenantId));
	}

	private Tenant require(long tenantId) {
		return this.tenantGateway.findById(tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
	}
}
