package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.vo.PackageSubscriberVO;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageOptionVO;
import com.lucidx.system.app.vo.ProductPackageVO;

/**
 * 产品包读用例。
 */
public interface ProductPackageQueryService {

	PageResult<ProductPackageVO> page(ProductPackagePageQuery query);

	ProductPackageVO detail(long packageId);

	PageResult<PackageSubscriberVO> subscribers(long packageId, ProductPackagePageQuery query);

	List<ProductPackageOptionVO> options();

	/**
	 * 产品包变更影响预览（只读，不落库）
	 */
	ProductPackageImpactVO previewImpact(ProductPackageImpactCmd cmd);
}
