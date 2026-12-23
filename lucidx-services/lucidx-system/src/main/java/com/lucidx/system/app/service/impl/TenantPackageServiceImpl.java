package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.dto.TenantPackageBindCmd;
import com.lucidx.system.app.service.TenantPackageService;
import com.lucidx.system.app.service.support.TenantPoolChange;
import com.lucidx.system.app.service.support.TenantPoolSynchronizer;
import com.lucidx.system.app.vo.TenantPackageConfigVO;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.domain.model.entity.Tenant;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户产品包配置用例实现。
 */
@Service
public class TenantPackageServiceImpl implements TenantPackageService {

	private final TenantGateway tenantGateway;
	private final ProductPackageGateway productPackageGateway;
	private final TenantResourceGateway tenantResourceGateway;
	private final TenantPoolSynchronizer tenantPoolSynchronizer;

	public TenantPackageServiceImpl(TenantGateway tenantGateway,
			ProductPackageGateway productPackageGateway,
					TenantResourceGateway tenantResourceGateway,
					TenantPoolSynchronizer tenantPoolSynchronizer) {
		this.tenantGateway = tenantGateway;
		this.productPackageGateway = productPackageGateway;
		this.tenantResourceGateway = tenantResourceGateway;
		this.tenantPoolSynchronizer = tenantPoolSynchronizer;
	}

	private static TenantPackagePreviewVO toPreviewVO(Tenant tenant, @Nullable ProductPackage targetPackage,
			Set<Long> packageResources, TenantPoolChange change) {
		TenantPackagePreviewVO vo = new TenantPackagePreviewVO();
		vo.setTenantId(tenant.getId());
		vo.setSourcePackageId(tenant.getPackageId());
		vo.setSessionVersion(tenant.getSessionVersion());
		vo.setPackageId(targetPackage == null ? null : targetPackage.getId());
		vo.setPackageName(targetPackage == null ? null : targetPackage.getPackageName());
		vo.setPackageResourceIds(sorted(packageResources));
		vo.setAddedResources(sorted(change.added()));
		vo.setRemovedResources(sorted(change.removed()));
		vo.setAddedCount(change.added().size());
		vo.setRemovedCount(change.removed().size());
		vo.setEffectivePoolCount(change.effectivePool().size());
		vo.setRoleGrantsToRevoke(change.cleanup().deletedRows());
		vo.setRolesAffected(change.cleanup().affectedRoles());
		vo.setSessionInvalidated(change.sessionInvalidated());
		return vo;
	}

	private static List<Long> sorted(Set<Long> ids) {
		return List.copyOf(new TreeSet<>(ids));
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public TenantPackageConfigVO config(long tenantId) {
		Tenant tenant = requireTenant(tenantId);
		ProductPackage productPackage = tenant.getPackageId() == null ? null
			: this.productPackageGateway.findById(tenant.getPackageId()).orElse(null);
		TenantPackageConfigVO vo = new TenantPackageConfigVO();
		vo.setTenantId(tenant.getId());
		vo.setTenantCode(tenant.getTenantCode());
		vo.setTenantName(tenant.getTenantName());
		vo.setTenantType(tenant.getTenantType());
		vo.setPackageId(tenant.getPackageId());
		vo.setPackageName(productPackage == null ? null : productPackage.getPackageName());
		vo.setPackageResourceIds(sorted(this.tenantResourceGateway.findPackageResourceIds(tenantId)));
		vo.setManualResourceIds(sorted(this.tenantResourceGateway.findManualResourceIds(tenantId)));
		vo.setEffectiveResourceIds(sorted(this.tenantResourceGateway.findResourceIds(tenantId)));
		return vo;
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public TenantPackagePreviewVO preview(long tenantId, TenantPackageBindCmd cmd) {
		Tenant tenant = requireTenant(tenantId);
		validate(tenant, cmd);
		ProductPackage targetPackage = resolvePackage(cmd.getPackageId(), false);
		Set<Long> packageResources = targetPackage == null ? Set.of()
			: this.productPackageGateway.findResourceIds(targetPackage.getId());
		TenantPoolChange change = this.tenantPoolSynchronizer.previewPackageChange(tenantId, packageResources);
		return toPreviewVO(tenant, targetPackage, packageResources, change);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:tenant:assign-package", targetType = "TENANT",
			tenantFromTarget = true)
	public TenantPackagePreviewVO bind(long tenantId, TenantPackageBindCmd cmd) {
		// 与产品包修改保持相同的加锁次序，确认时在锁内重新计算实际权限影响。
		ProductPackage targetPackage = resolvePackage(cmd.getPackageId(), true);
		this.tenantGateway.lockPermissions(tenantId);
		Tenant tenant = requireTenant(tenantId);
		validate(tenant, cmd);
		Tenant bound = tenant.bindPackage(cmd.getPackageId());
		Set<Long> packageResources = targetPackage == null ? Set.of()
			: this.productPackageGateway.findResourceIds(targetPackage.getId());
		if (cmd.getExpectedPreview() != null) {
			TenantPoolChange actual = this.tenantPoolSynchronizer.previewPackageChange(tenantId, packageResources);
			if (!cmd.getExpectedPreview().equals(toPreviewVO(tenant, targetPackage, packageResources, actual))) {
				throw new ServiceException(ErrorCode.CONFLICT, "产品包或权限影响已变化，请重新加载并确认");
			}
		}
		TenantPoolChange change = this.tenantPoolSynchronizer.applyPackageChange(tenantId, packageResources);
		if (!Objects.equals(tenant.getPackageId(), bound.getPackageId())) {
			this.tenantGateway.updatePackageId(tenantId, bound.getPackageId());
		}
		return toPreviewVO(tenant, targetPackage, packageResources, change);
	}

	private static void validate(Tenant tenant, TenantPackageBindCmd cmd) {
		if (tenant.platform()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台租户不允许配置产品包");
		}
		if (!cmd.isPackageSpecified()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请明确选择或清空产品包");
		}
	}

	private @Nullable ProductPackage resolvePackage(@Nullable Long packageId, boolean lock) {
		if (packageId == null) {
			return null;
		}
		return (lock ? this.productPackageGateway.findForBinding(packageId)
				: this.productPackageGateway.findById(packageId))
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在: " + packageId));
	}

	private Tenant requireTenant(long tenantId) {
		return this.tenantGateway.findById(tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
	}
}
