package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.service.support.PackageResourceClosureService;
import com.lucidx.system.app.service.support.TenantPoolChange;
import com.lucidx.system.app.service.support.TenantPoolSynchronizer;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageOptionVO;
import com.lucidx.system.app.vo.ProductPackageVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.domain.model.entity.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 产品包读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class ProductPackageQueryServiceImpl implements ProductPackageQueryService {

    private final ProductPackageGateway productPackageGateway;
    private final TenantGateway tenantGateway;
    private final ResourceGateway resourceGateway;
    private final PackageResourceClosureService closureService;
    private final TenantPoolSynchronizer tenantPoolSynchronizer;

    public ProductPackageQueryServiceImpl(ProductPackageGateway productPackageGateway,
                                          TenantGateway tenantGateway,
                                          ResourceGateway resourceGateway,
                                          PackageResourceClosureService closureService,
                                          TenantPoolSynchronizer tenantPoolSynchronizer) {
        this.productPackageGateway = productPackageGateway;
        this.tenantGateway = tenantGateway;
        this.resourceGateway = resourceGateway;
        this.closureService = closureService;
        this.tenantPoolSynchronizer = tenantPoolSynchronizer;
    }

    @Override
    public PageResult<ProductPackageVO> page(ProductPackagePageQuery query) {
        PageResult<ProductPackage> result = productPackageGateway.page(query.getKeyword(),
                query.getPageNum(), query.getPageSize());
        Map<Long, Resource> resources = resourcesById();
        List<ProductPackageVO> records = result.records().stream()
                .map(pkg -> toVO(pkg, productPackageGateway.findResourceIds(pkg.getId()), resources))
                .toList();
        return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public ProductPackageVO detail(long packageId) {
        ProductPackage productPackage = require(packageId);
        return toVO(productPackage, productPackageGateway.findResourceIds(packageId), resourcesById());
    }

    @Override
    public List<ProductPackageOptionVO> options() {
        return productPackageGateway.listAll().stream().map(pkg -> {
            ProductPackageOptionVO vo = new ProductPackageOptionVO();
            vo.setId(pkg.getId());
            vo.setPackageCode(pkg.getPackageCode());
            vo.setPackageName(pkg.getPackageName());
            return vo;
        }).toList();
    }

    @Override
    public ProductPackageImpactVO previewImpact(ProductPackageImpactCmd cmd) {
        ProductPackage existing = cmd.getPackageId() == null ? null : require(cmd.getPackageId());
        Set<Long> newClosure = closureService.resolveSelected(cmd.getResourceIds());
        Set<Long> oldClosure = existing == null ? Set.of()
                : productPackageGateway.findResourceIds(existing.getId());
        List<Long> added = difference(newClosure, oldClosure);
        List<Long> removed = difference(oldClosure, newClosure);
        List<Long> tenantIds = existing == null ? List.of()
                : tenantGateway.findIdsByPackageId(existing.getId());

        long roleGrants = 0L;
        long roles = 0L;
        long sessionInvalidated = 0L;
        for (Long tenantId : tenantIds) {
            TenantPoolChange change = tenantPoolSynchronizer.previewPackageChange(tenantId, newClosure);
            roleGrants += change.cleanup().deletedRows();
            roles += change.cleanup().affectedRoles();
            if (change.sessionInvalidated()) {
                sessionInvalidated++;
            }
        }
        ProductPackageImpactVO vo = new ProductPackageImpactVO();
        vo.setPackageId(cmd.getPackageId());
        vo.setAddedResources(added);
        vo.setRemovedResources(removed);
        vo.setAddedCount(added.size());
        vo.setRemovedCount(removed.size());
        vo.setTotalResourceCount(newClosure.size());
        vo.setAffectedTenants(tenantIds.size());
        vo.setRoleGrantsToRevoke(roleGrants);
        vo.setRolesAffected(roles);
        vo.setSessionInvalidatedTenants(sessionInvalidated);
        vo.setChanged(!added.isEmpty() || !removed.isEmpty() || roleGrants > 0);
        return vo;
    }

    private ProductPackageVO toVO(ProductPackage productPackage, Set<Long> resourceIds,
                                  Map<Long, Resource> resources) {
        int menuCount = 0;
        int buttonCount = 0;
        int apiCount = 0;
        for (Long resourceId : resourceIds) {
            Resource resource = resources.get(resourceId);
            if (resource == null) {
                continue;
            }
            if (resource.isDir() || resource.isMenu()) {
                menuCount++;
            } else if ("BUTTON".equals(resource.getResourceType())) {
                buttonCount++;
            } else if ("API".equals(resource.getResourceType())) {
                apiCount++;
            }
        }
        ProductPackageVO vo = new ProductPackageVO();
        vo.setId(productPackage.getId());
        vo.setPackageCode(productPackage.getPackageCode());
        vo.setPackageName(productPackage.getPackageName());
        vo.setRemark(productPackage.getRemark());
        vo.setResourceIds(new TreeSet<>(resourceIds).stream().toList());
        vo.setMenuCount(menuCount);
        vo.setButtonCount(buttonCount);
        vo.setApiCount(apiCount);
        vo.setTotalResourceCount(resourceIds.size());
        vo.setTenantCount(tenantGateway.countByPackageId(productPackage.getId()));
        return vo;
    }

    private Map<Long, Resource> resourcesById() {
        return resourceGateway.findAllNodes().stream()
                .collect(Collectors.toMap(Resource::getId, Function.identity(), (a, b) -> a));
    }

    private ProductPackage require(long packageId) {
        return productPackageGateway.findById(packageId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在: " + packageId));
    }

    private static List<Long> difference(Set<Long> left, Set<Long> right) {
        Set<Long> result = new TreeSet<>(left);
        result.removeAll(right);
        return List.copyOf(result);
    }
}
