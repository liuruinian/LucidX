package com.lucidx.system.app.service.impl;

import java.util.Set;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.support.PackageImpactService;
import com.lucidx.system.app.service.support.PackageResourceClosureService;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import org.jspecify.annotations.Nullable;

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
	private final PackageImpactService impacts;

	public ProductPackageCommandServiceImpl(ProductPackageGateway productPackageGateway,
			TenantGateway tenantGateway,
			PackageResourceClosureService closureService, PackageImpactService impacts) {
		this.productPackageGateway = productPackageGateway;
		this.tenantGateway = tenantGateway;
		this.closureService = closureService;
		this.impacts = impacts;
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
		Set<Long> original = this.productPackageGateway.findResourceIds(existing.getId());
		PackageImpactService.requireRevision(existing, original, cmd.getExpectedRevision());
		Set<Long> target = this.closureService.resolveSelected(cmd.getResourceIds(), original);
		if ((cmd.getExpectedRevision() == null) != (cmd.getExpectedImpact() == null)) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请同时提交原版本和已确认的产品包影响");
		}
		if (cmd.getExpectedImpact() != null) {
			this.impacts.confirm(existing.getId(), original, target, cmd.getExpectedImpact());
		}

		ProductPackage updated = existing.updateProfile(cmd.getPackageName(), cmd.getRemark());
		if (!existing.getPackageName().equals(updated.getPackageName())
				|| !existing.getRemark().equals(updated.getRemark()) || !original.equals(target)) {
			this.productPackageGateway.update(updated);
		}
		if (!original.equals(target)) {
			this.productPackageGateway.replaceResources(existing.getId(), target);
		}
		return this.impacts.apply(existing.getId(), original, target);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:package:delete", targetType = "PACKAGE")
	public void delete(long packageId) {
		remove(packageId, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:package:delete", targetType = "PACKAGE")
	public void delete(long packageId, @Nullable String expectedRevision) {
		remove(packageId, expectedRevision);
	}

	private void remove(long packageId, @Nullable String expectedRevision) {
		ProductPackage existing = require(packageId);
		if (expectedRevision != null) {
			PackageImpactService.requireRevision(existing,
				this.productPackageGateway.findResourceIds(packageId), expectedRevision);
		}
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
