package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import org.jspecify.annotations.Nullable;

/**
 * 产品包写用例。
 */
public interface ProductPackageCommandService {

	/**
	 * 新建产品包并写入展开后的资源闭包，返回雪花主键
	 */
	long create(ProductPackageCreateCmd cmd);

	/**
	 * 编辑产品包并自动同步已绑定租户的 PACKAGE 权限池与超权角色授权
	 */
	ProductPackageImpactVO update(ProductPackageUpdateCmd cmd);

	/**
	 * 物理删除产品包；仍被租户绑定时拒绝
	 */
	void delete(long packageId);

	void delete(long packageId, @Nullable String expectedRevision);
}
