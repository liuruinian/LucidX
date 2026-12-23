package com.lucidx.system.app.vo;

import java.io.Serializable;
import java.util.List;

import lombok.Data;

/**
 * 产品包变更影响预览/更新结果。
 */
@Data
public class ProductPackageImpactVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long packageId;

	/** 标记此次预览所依据的绑定企业、会话版本和资源影响，不向无租户权限的调用者返回企业身份。 */
	private String impactRevision;

	private List<Long> addedResources;

	private List<Long> removedResources;

	private int addedCount;

	private int removedCount;

	/**
	 * 更新后的套餐资源闭包总数
	 */
	private int totalResourceCount;

	/**
	 * 绑定该产品包的租户数（受影响范围）
	 */
	private long affectedTenants;

	/**
	 * 待清理/已清理的超权角色授权行数
	 */
	private long roleGrantsToRevoke;

	/**
	 * 涉及的角色数
	 */
	private long rolesAffected;

	/**
	 * 会话版本会/已递增的租户数
	 */
	private long sessionInvalidatedTenants;

	/**
	 * 是否存在实际权限或角色授权变化
	 */
	private boolean changed;
}
