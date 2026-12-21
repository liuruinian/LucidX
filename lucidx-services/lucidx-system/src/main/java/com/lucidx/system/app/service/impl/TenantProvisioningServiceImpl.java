package com.lucidx.system.app.service.impl;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantPackageBindCmd;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantPackageService;
import com.lucidx.system.app.service.TenantProvisioningService;
import com.lucidx.system.app.service.support.PackageResourceClosureService;
import com.lucidx.system.app.service.support.ProvisioningProof;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.ProvisioningVO;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;
import com.lucidx.system.domain.gateway.ProvisioningGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProvisionedTenant;
import com.lucidx.system.domain.model.entity.ProvisioningRecord;
import com.lucidx.system.domain.model.entity.Tenant;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@ConditionalOnProperty(name = "lucidx.provisioning.enabled", havingValue = "true")
public class TenantProvisioningServiceImpl implements TenantProvisioningService {
	private final SaasAccess access;

	private final ProvisioningGateway requests;

	private final ProvisioningProof proof;

	private final TenantCommandService tenants;

	private final TenantGateway directory;

	private final TenantPackageService packages;

	private final PackageResourceClosureService resourceCheck;

	private final TenantBootstrap bootstrap;

	public TenantProvisioningServiceImpl(
		SaasAccess access,
		ProvisioningGateway requests,
		ProvisioningProof proof,
		TenantCommandService tenants,
		TenantGateway directory,
		TenantPackageService packages,
		PackageResourceClosureService resourceCheck,
		TenantBootstrap bootstrap
	) {
		this.access = access;
		this.requests = requests;
		this.proof = proof;
		this.tenants = tenants;
		this.directory = directory;
		this.packages = packages;
		this.resourceCheck = resourceCheck;
		this.bootstrap = bootstrap;
	}

	@Override
	@Transactional
	@Audited(
		operation = "system:tenant:provision",
		targetType = "TENANT",
		fromResult = true,
		targetProperty = "tenantId",
		tenantFromTarget = true
	)
	public ProvisioningVO provision(UUID requestId, ProvisionTenantCmd command) {
		long actor = authorize();
		Optional<ProvisioningRecord> existing = this.requests.lockRequest(requestId);
		if (existing.isPresent()) {
			ProvisioningRecord previous = existing.get();
			if (previous.operatorId() != actor || !this.proof.matches(command, previous.requestProof())) {
				throw new ServiceException(ErrorCode.CONFLICT, "幂等键已关联其他开通请求");
			}
			return ProvisioningVO.from(previous.result());
		}

		this.requests.lockPackage(command.packageId());
		long tenantId = createTenant(command);
		TenantPackageBindCmd bind = new TenantPackageBindCmd();
		bind.setPackageId(command.packageId());
		TenantPackagePreviewVO pool = this.packages.bind(tenantId, bind);
		Set<Long> grants = this.resourceCheck.resolveSelected(pool.getPackageResourceIds());

		Tenant enterprise = this.directory.findById(tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
		LxTenant target = LxTenant.of(tenantId, enterprise.getTenantCode(), IsolationMode.ROW,
				enterprise.getSessionVersion());
		LxTenant acting = LxTenant.actingAs(target, Long.toString(actor));
		ProvisionedTenant result = TenantContextHolder.callWith(acting,
				() -> this.bootstrap.initialize(command, grants));

		this.requests.complete(new ProvisioningRecord(requestId, actor, this.proof.encode(command), result));
		return ProvisioningVO.from(result);
	}

	private long authorize() {
		LxTenant caller = TenantContextHolder.require();
		if (!LxConstants.PLATFORM_TENANT_CODE.equals(caller.tenantCode())
			|| !this.directory.findById(caller.tenantId()).map(Tenant::platform).orElse(false)) {
			throw new ServiceException(ErrorCode.FORBIDDEN);
		}
		DataScopePolicy operator = this.access.require("system:tenant:provision");
		this.access.require("system:tenant:create");
		this.access.require("system:tenant:assign-package");
		return operator.userId();
	}

	private long createTenant(ProvisionTenantCmd command) {
		TenantCreateCmd tenant = new TenantCreateCmd();
		tenant.setTenantCode(command.tenantCode());
		tenant.setTenantName(command.tenantName());
		tenant.setTenantType(Tenant.TYPE_ENTERPRISE);
		tenant.setIsolationMode(IsolationMode.ROW.name());
		return this.tenants.create(tenant);
	}
}
