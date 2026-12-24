package com.lucidx.system.app.service.impl;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.TenantAssembler;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.service.support.TenantManagementChecks;
import com.lucidx.system.app.vo.TenantDeletionVO;
import com.lucidx.system.app.vo.TenantVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.domain.model.entity.Tenant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户读用例实现。
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class TenantQueryServiceImpl implements TenantQueryService {

	private final TenantGateway tenantGateway;
	private final ProductPackageGateway productPackageGateway;
	private final TenantManagementChecks checks;

	public TenantQueryServiceImpl(TenantGateway tenantGateway, ProductPackageGateway productPackageGateway,
			TenantManagementChecks checks) {
		this.tenantGateway = tenantGateway;
		this.productPackageGateway = productPackageGateway;
		this.checks = checks;
	}

	@Override
	public PageResult<TenantVO> page(TenantPageQuery query) {
		PageResult<Tenant> result = this.tenantGateway.page(query.getKeyword(), query.getStatus(),
			query.getValidity(), query.getPageNum(), query.getPageSize(), query.getOrderBy(),
			query.getOrderDirection());
		Map<Long, String> packageNames = packageNames(result.records().stream()
			.map(Tenant::getPackageId)
			.filter(Objects::nonNull)
			.collect(Collectors.toSet()));
		Map<Long, TenantGateway.Usage> usage = this.tenantGateway.usage(result.records().stream()
			.map(Tenant::getId).toList()).stream()
			.collect(Collectors.toMap(TenantGateway.Usage::tenantId, item -> item));
		List<TenantVO> records = result.records().stream()
			.map(tenant -> {
				String name = tenant.getPackageId() == null ? null : packageNames.get(tenant.getPackageId());
				return withUsage(TenantAssembler.toVO(tenant, name), usage.get(tenant.getId()));
			})
			.toList();
		return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public TenantVO detail(long tenantId) {
		Tenant tenant = this.tenantGateway.findById(tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
		String packageName = tenant.getPackageId() == null ? null
			: this.productPackageGateway.findById(tenant.getPackageId())
			.map(ProductPackage::getPackageName).orElse(null);
		return withUsage(TenantAssembler.toVO(tenant, packageName), this.checks.usage(tenantId, null));
	}

	@Override
	public TenantDeletionVO deletion(long tenantId) {
		Tenant tenant = this.tenantGateway.findById(tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在或已删除"));
		return new TenantDeletionVO(tenantId, tenant.getTenantCode(), tenant.getTenantName(),
			this.checks.usage(tenantId, null).revision(), this.checks.blockers(tenant));
	}

	private static TenantVO withUsage(TenantVO tenant, TenantGateway.Usage usage) {
		if (usage == null) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户信息已变化，请重新加载");
		}
		tenant.setUsedAccounts(usage.usedAccounts());
		tenant.setRevision(usage.revision());
		return tenant;
	}

	private Map<Long, String> packageNames(Collection<Long> packageIds) {
		if (packageIds.isEmpty()) {
			return Map.of();
		}
		return this.productPackageGateway.findByIds(packageIds).stream()
			.collect(Collectors.toMap(ProductPackage::getId, ProductPackage::getPackageName, (first, second) -> first));
	}

	@Override
	@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
	public TenantInfoDTO snapshotByCode(String tenantCode) {
		// 认证链路区分「企业编码不存在」与「密码错误」：这里必须返回 NOT_FOUND，
		// 不能抛 UNAUTHORIZED，否则用户永远不知道是编码输错了
		return this.tenantGateway.findAccessByCode(tenantCode)
			.map(TenantAssembler::toInfoDTO)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantCode));
	}

	@Override
	@Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
	public TenantInfoDTO snapshotById(long tenantId) {
		return this.tenantGateway.findAccess(tenantId)
			.map(TenantAssembler::toInfoDTO)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在"));
	}
}
