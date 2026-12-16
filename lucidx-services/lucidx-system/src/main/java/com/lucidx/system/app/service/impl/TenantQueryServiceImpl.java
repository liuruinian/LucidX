package com.lucidx.system.app.service.impl;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.TenantAssembler;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.domain.model.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 租户读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class TenantQueryServiceImpl implements TenantQueryService {

    private final TenantGateway tenantGateway;
    private final ProductPackageGateway productPackageGateway;

    public TenantQueryServiceImpl(TenantGateway tenantGateway, ProductPackageGateway productPackageGateway) {
        this.tenantGateway = tenantGateway;
        this.productPackageGateway = productPackageGateway;
    }

    @Override
    public PageResult<TenantVO> page(TenantPageQuery query) {
        PageResult<Tenant> result = tenantGateway.page(query.getKeyword(), query.getStatus(),
                query.getPageNum(), query.getPageSize());
        Map<Long, String> packageNames = packageNames(result.records().stream()
                .map(Tenant::getPackageId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<TenantVO> records = result.records().stream()
                .map(tenant -> TenantAssembler.toVO(tenant,
                        tenant.getPackageId() == null ? null : packageNames.get(tenant.getPackageId())))
                .toList();
        return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public TenantVO detail(long tenantId) {
        Tenant tenant = tenantGateway.findById(tenantId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
        String packageName = tenant.getPackageId() == null ? null
                : productPackageGateway.findById(tenant.getPackageId())
                        .map(ProductPackage::getPackageName).orElse(null);
        return TenantAssembler.toVO(tenant, packageName);
    }

    private Map<Long, String> packageNames(Collection<Long> packageIds) {
        if (packageIds.isEmpty()) {
            return Map.of();
        }
        return productPackageGateway.findByIds(packageIds).stream()
                .collect(Collectors.toMap(ProductPackage::getId, ProductPackage::getPackageName, (a, b) -> a));
    }

    @Override
    public TenantInfoDTO snapshotByCode(String tenantCode) {
        // 认证链路区分「企业编码不存在」与「密码错误」：这里必须返回 NOT_FOUND，
        // 不能抛 UNAUTHORIZED，否则用户永远不知道是编码输错了
        return tenantGateway.findByCode(tenantCode)
                .map(TenantAssembler::toInfoDTO)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantCode));
    }

    @Override
    public TenantInfoDTO snapshotById(long tenantId) {
        return tenantGateway.findById(tenantId)
                .map(TenantAssembler::toInfoDTO)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
    }
}
