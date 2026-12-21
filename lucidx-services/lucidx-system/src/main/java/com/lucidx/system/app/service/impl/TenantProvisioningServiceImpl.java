package com.lucidx.system.app.service.impl;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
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
import com.lucidx.system.domain.gateway.ProvisioningGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProvisioningRecord;
import com.lucidx.system.domain.model.entity.Tenant;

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
        var existing = requests.lockRequest(requestId);
        if (existing.isPresent()) {
            var previous = existing.get();
            if (previous.operatorId() != actor || !proof.matches(command, previous.requestProof())) {
                throw new ServiceException(ErrorCode.CONFLICT, "幂等键已关联其他开通请求");
            }
            return ProvisioningVO.from(previous.result());
        }

        requests.lockPackage(command.packageId());
        long tenantId = createTenant(command);
        var bind = new TenantPackageBindCmd();
        bind.setPackageId(command.packageId());
        var pool = packages.bind(tenantId, bind);
        var grants = resourceCheck.resolveSelected(pool.getPackageResourceIds());

        var enterprise = directory.findById(tenantId)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
        var target = LxTenant.of(tenantId, enterprise.getTenantCode(), IsolationMode.ROW, enterprise.getSessionVersion());
        var acting = LxTenant.actingAs(target, Long.toString(actor));
        var result = TenantContextHolder.callWith(acting, () -> bootstrap.initialize(command, grants));

        requests.complete(new ProvisioningRecord(requestId, actor, proof.encode(command), result));
        return ProvisioningVO.from(result);
    }

    private long authorize() {
        var caller = TenantContextHolder.require();
        if (!LxConstants.PLATFORM_TENANT_CODE.equals(caller.tenantCode())
            || !directory.findById(caller.tenantId()).map(Tenant::platform).orElse(false)) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        var operator = access.require("system:tenant:provision");
        access.require("system:tenant:create");
        access.require("system:tenant:assign-package");
        return operator.userId();
    }

    private long createTenant(ProvisionTenantCmd command) {
        var tenant = new TenantCreateCmd();
        tenant.setTenantCode(command.tenantCode());
        tenant.setTenantName(command.tenantName());
        tenant.setTenantType(Tenant.TYPE_ENTERPRISE);
        tenant.setIsolationMode(IsolationMode.ROW.name());
        return tenants.create(tenant);
    }
}
