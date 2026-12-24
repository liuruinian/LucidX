package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.service.support.PackageImpactService;
import com.lucidx.system.app.service.support.PackageResourceClosureService;
import com.lucidx.system.app.vo.PackageSubscriberVO;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageOptionVO;
import com.lucidx.system.app.vo.ProductPackageVO;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.ProductPackageGateway.BindingCount;
import com.lucidx.system.domain.gateway.ProductPackageGateway.ResourceLink;
import com.lucidx.system.domain.gateway.ProductPackageGateway.Subscriber;
import com.lucidx.system.domain.model.entity.ProductPackage;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 同一次查询的资料、显式资源及绑定数量来自一致的数据库视图。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ProductPackageQueryServiceImpl implements ProductPackageQueryService {

	private final ProductPackageGateway packages;
	private final PackageResourceClosureService resources;
	private final PackageImpactService impacts;

	public ProductPackageQueryServiceImpl(ProductPackageGateway packages, PackageResourceClosureService resources,
			PackageImpactService impacts) {
		this.packages = packages;
		this.resources = resources;
		this.impacts = impacts;
	}

	@Override
	public PageResult<ProductPackageVO> page(ProductPackagePageQuery query) {
		PageResult<ProductPackage> result = this.packages.page(query.getKeyword(), query.getBinding(),
			query.getPageNum(), query.getPageSize(), query.getOrderBy(), query.getOrderDirection());
		return PageResult.of(views(result.records()), result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public ProductPackageVO detail(long packageId) {
		return views(List.of(require(packageId))).getFirst();
	}

	@Override
	public PageResult<PackageSubscriberVO> subscribers(long packageId, ProductPackagePageQuery query) {
		require(packageId);
		PageResult<Subscriber> result = this.packages.subscribers(packageId, query.getKeyword(),
			query.getPageNum(), query.getPageSize());
		List<PackageSubscriberVO> records = result.records().stream()
			.map(item -> new PackageSubscriberVO(item.tenantId(), item.tenantCode(), item.tenantName(), item.status()))
			.toList();
		return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public List<ProductPackageOptionVO> options() {
		return this.packages.listAll().stream().map(pkg -> {
			ProductPackageOptionVO vo = new ProductPackageOptionVO();
			vo.setId(pkg.getId());
			vo.setPackageCode(pkg.getPackageCode());
			vo.setPackageName(pkg.getPackageName());
			return vo;
		}).toList();
	}

	@Override
	public ProductPackageImpactVO previewImpact(ProductPackageImpactCmd cmd) {
		Set<Long> original = Set.of();
		if (cmd.getPackageId() != null) {
			ProductPackage existing = require(cmd.getPackageId());
			original = this.packages.findResourceIds(existing.getId());
			PackageImpactService.requireRevision(existing, original, cmd.getExpectedRevision());
		}
		Set<Long> target = this.resources.resolveSelected(cmd.getResourceIds(), original);
		return this.impacts.preview(cmd.getPackageId(), original, target);
	}

	private List<ProductPackageVO> views(List<ProductPackage> records) {
		if (records.isEmpty()) {
			return List.of();
		}
		List<Long> ids = records.stream().map(ProductPackage::getId).toList();
		Map<Long, List<ResourceLink>> grouped = this.packages.links(ids).stream()
			.collect(Collectors.groupingBy(ResourceLink::packageId));
		Map<Long, Long> counts = this.packages.counts(ids).stream()
			.collect(Collectors.toMap(BindingCount::packageId, BindingCount::total));
		return records.stream().map(pkg -> toVO(pkg, grouped.getOrDefault(pkg.getId(), List.of()),
			counts.getOrDefault(pkg.getId(), 0L))).toList();
	}

	private static ProductPackageVO toVO(ProductPackage plan, List<ResourceLink> links, long tenantCount) {
		int menus = 0;
		int buttons = 0;
		int apis = 0;
		Set<Long> ids = new TreeSet<>();
		for (ResourceLink link : links) {
			ids.add(link.resourceId());
			if ("DIR".equals(link.resourceType()) || "MENU".equals(link.resourceType())) {
				menus++;
			}
			else if ("BUTTON".equals(link.resourceType())) {
				buttons++;
			}
			else if ("API".equals(link.resourceType())) {
				apis++;
			}
		}
		ProductPackageVO vo = new ProductPackageVO();
		vo.setId(plan.getId());
		vo.setPackageCode(plan.getPackageCode());
		vo.setPackageName(plan.getPackageName());
		vo.setRemark(plan.getRemark());
		vo.setResourceIds(List.copyOf(ids));
		vo.setRevision(PackageImpactService.revision(plan, ids));
		vo.setMenuCount(menus);
		vo.setButtonCount(buttons);
		vo.setApiCount(apis);
		vo.setTotalResourceCount(ids.size());
		vo.setTenantCount(tenantCount);
		return vo;
	}

	private ProductPackage require(long packageId) {
		return this.packages.findById(packageId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在或已删除"));
	}
}
