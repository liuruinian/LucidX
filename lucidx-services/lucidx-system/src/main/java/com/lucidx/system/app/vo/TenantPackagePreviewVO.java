package com.lucidx.system.app.vo;

import java.io.Serializable;
import java.util.List;

import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 租户换包/清空预览或绑定结果。
 */
@Data
public class TenantPackagePreviewVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long tenantId;

	private @Nullable Long sourcePackageId;

	private Long sessionVersion;

	private Long packageId;

	private String packageName;

	/**
	 * 目标产品包的资源闭包（清空时为空）
	 */
	private List<Long> packageResourceIds;

	/**
	 * 相对当前有效权限池新增的资源
	 */
	private List<Long> addedResources;

	/**
	 * 相对当前有效权限池回收的资源
	 */
	private List<Long> removedResources;

	private int addedCount;

	private int removedCount;

	/**
	 * 变更后的有效权限池数量
	 */
	private int effectivePoolCount;

	/**
	 * 待清理/已清理的超权角色授权行数
	 */
	private long roleGrantsToRevoke;

	/**
	 * 涉及的角色数
	 */
	private long rolesAffected;

	/**
	 * 本次操作是否会/已使租户会话失效
	 */
	private boolean sessionInvalidated;
}
