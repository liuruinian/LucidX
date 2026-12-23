package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.support.PackageResourceClosureService;
import com.lucidx.system.app.service.support.TenantPoolChange;
import com.lucidx.system.app.service.support.TenantPoolSynchronizer;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产品包写用例实现。
 */
@Service
public class ProductPackageCommandServiceImpl implements ProductPackageCommandService {

	private final ProductPackageGateway productPackageGateway;
	private final TenantGateway tenantGateway;
	private final PackageResourceClosureService closureService;
	private final TenantPoolSynchronizer tenantPoolSynchronizer;

	public ProductPackageCommandServiceImpl(ProductPackageGateway productPackageGateway,
			TenantGateway tenantGateway,
					PackageResourceClosureService closureService,
					TenantPoolSynchronizer tenantPoolSynchronizer) {
		this.productPackageGateway = productPackageGateway;
		this.tenantGateway = tenantGateway;
		this.closureService = closureService;
		this.tenantPoolSynchronizer = tenantPoolSynchronizer;
	}

	private static List<Long> difference(Set<Long> left, Set<Long> right) {
		Set<Long> result = new TreeSet<>(left);
		result.removeAll(right);
		return List.copyOf(result);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:package:create", targetType = "PACKAGE", fromResult = true)
	public long create(ProductPackageCreateCmd cmd) {
		if (this.productPackageGateway.existsByCode(cmd.getPackageCode(), null)) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包编码已存在: " + cmd.getPackageCode());
		}
		if (this.productPackageGateway.existsByName(cmd.getPackageName(), null)) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包名称已存在: " + cmd.getPackageName());
		}
		Set<Long> closure = this.closureService.resolveSelected(cmd.getResourceIds());
		ProductPackage productPackage = ProductPackage.create(IdGenerator.nextId(),
			cmd.getPackageCode(), cmd.getPackageName(), cmd.getRemark());
		this.productPackageGateway.insert(productPackage);
		this.productPackageGateway.replaceResources(productPackage.getId(), closure);
		return productPackage.getId();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:package:update", targetType = "PACKAGE")
	public ProductPackageImpactVO update(ProductPackageUpdateCmd cmd) {
		ProductPackage existing = require(cmd.getId());
		if (this.productPackageGateway.existsByName(cmd.getPackageName(), existing.getId())) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包名称已存在: " + cmd.getPackageName());
		}
		Set<Long> newClosure = this.closureService.resolveSelected(cmd.getResourceIds());
		Set<Long> oldClosure = this.productPackageGateway.findResourceIds(existing.getId());
		List<Long> added = difference(newClosure, oldClosure);
		List<Long> removed = difference(oldClosure, newClosure);

		ProductPackage updated = existing.updateProfile(cmd.getPackageName(), cmd.getRemark());
		this.productPackageGateway.update(updated);
		this.productPackageGateway.replaceResources(existing.getId(), newClosure);

		long roleGrants = 0L;
		long roles = 0L;
		long sessionInvalidated = 0L;
		List<Long> tenantIds = this.tenantGateway.findIdsByPackageId(existing.getId());
		int affected = 0;
		for (Long tenantId : tenantIds) {
			// 在等锁期间企业可能已经换包，不能再向它写入旧产品包的权限。
			this.tenantGateway.lockPermissions(tenantId);
			if (this.tenantGateway.findById(tenantId)
					.filter(tenant -> existing.getId().equals(tenant.getPackageId())).isEmpty()) {
				continue;
			}
			affected++;
			TenantPoolChange change = this.tenantPoolSynchronizer.applyPackageChange(tenantId, newClosure);
			roleGrants += change.cleanup().deletedRows();
			roles += change.cleanup().affectedRoles();
			if (change.sessionInvalidated()) {
				sessionInvalidated++;
			}
		}
		ProductPackageImpactVO vo = new ProductPackageImpactVO();
		vo.setPackageId(existing.getId());
		vo.setAddedResources(added);
		vo.setRemovedResources(removed);
		vo.setAddedCount(added.size());
		vo.setRemovedCount(removed.size());
		vo.setTotalResourceCount(newClosure.size());
		vo.setAffectedTenants(affected);
		vo.setRoleGrantsToRevoke(roleGrants);
		vo.setRolesAffected(roles);
		vo.setSessionInvalidatedTenants(sessionInvalidated);
		vo.setChanged(!added.isEmpty() || !removed.isEmpty() || roleGrants > 0);
		return vo;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:package:delete", targetType = "PACKAGE")
	public void delete(long packageId) {
		require(packageId);
		long boundTenants = this.tenantGateway.countByPackageId(packageId);
		if (boundTenants > 0) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"产品包仍被 " + boundTenants + " 个租户绑定，请先解除绑定后再删除: " + packageId);
		}
		this.productPackageGateway.deleteById(packageId);
	}

	private ProductPackage require(long packageId) {
		return this.productPackageGateway.findForUpdate(packageId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在: " + packageId));
	}
}
