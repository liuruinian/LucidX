package com.lucidx.system.app.service.impl;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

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

    @Override
    @Transactional(readOnly = true)
    public TenantPackageConfigVO config(long tenantId) {
        Tenant tenant = requireTenant(tenantId);
        ProductPackage productPackage = tenant.getPackageId() == null ? null
                : productPackageGateway.findById(tenant.getPackageId()).orElse(null);
        TenantPackageConfigVO vo = new TenantPackageConfigVO();
        vo.setTenantId(tenant.getId());
        vo.setTenantCode(tenant.getTenantCode());
        vo.setTenantName(tenant.getTenantName());
        vo.setTenantType(tenant.getTenantType());
        vo.setPackageId(tenant.getPackageId());
        vo.setPackageName(productPackage == null ? null : productPackage.getPackageName());
        vo.setPackageResourceIds(sorted(tenantResourceGateway.findPackageResourceIds(tenantId)));
        vo.setManualResourceIds(sorted(tenantResourceGateway.findManualResourceIds(tenantId)));
        vo.setEffectiveResourceIds(sorted(tenantResourceGateway.findResourceIds(tenantId)));
        return vo;
    }

    @Override
    @Transactional(readOnly = true)
    public TenantPackagePreviewVO preview(long tenantId, TenantPackageBindCmd cmd) {
        Tenant tenant = requireTenant(tenantId);
        if (tenant.platform()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台租户不允许配置产品包");
        }
        ProductPackage targetPackage = resolvePackage(cmd.getPackageId());
        Set<Long> packageResources = targetPackage == null ? Set.of()
                : productPackageGateway.findResourceIds(targetPackage.getId());
        TenantPoolChange change = tenantPoolSynchronizer.previewPackageChange(tenantId, packageResources);
        return toPreviewVO(tenantId, targetPackage, packageResources, change);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:assign-package",targetType="TENANT",tenantFromTarget=true)
    public TenantPackagePreviewVO bind(long tenantId, TenantPackageBindCmd cmd) {
        Tenant tenant = requireTenant(tenantId);
        Tenant bound = tenant.bindPackage(cmd.getPackageId());
        ProductPackage targetPackage = resolvePackage(cmd.getPackageId());
        Set<Long> packageResources = targetPackage == null ? Set.of()
                : productPackageGateway.findResourceIds(targetPackage.getId());
        TenantPoolChange change = tenantPoolSynchronizer.applyPackageChange(tenantId, packageResources);
        if (!Objects.equals(tenant.getPackageId(), bound.getPackageId())) {
            tenantGateway.updatePackageId(tenantId, bound.getPackageId());
        }
        return toPreviewVO(tenantId, targetPackage, packageResources, change);
    }

    private ProductPackage resolvePackage(Long packageId) {
        if (packageId == null) {
            return null;
        }
        return productPackageGateway.findById(packageId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在: " + packageId));
    }

    private Tenant requireTenant(long tenantId) {
        return tenantGateway.findById(tenantId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
    }

    private static TenantPackagePreviewVO toPreviewVO(long tenantId, ProductPackage targetPackage,
                                                      Set<Long> packageResources, TenantPoolChange change) {
        TenantPackagePreviewVO vo = new TenantPackagePreviewVO();
        vo.setTenantId(tenantId);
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
}
