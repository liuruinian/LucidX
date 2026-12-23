package com.lucidx.system.app.vo;

import java.io.Serializable;
import java.util.List;

import lombok.Data;

/**
 * 角色列表/详情响应。
 */
@Data
public class RoleVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long id;

	/** 平台总览需要区分不同租户的同名角色。 */
	private String tenantCode;

	private String tenantName;

	private Boolean readOnly;

	private String roleCode;

	private String roleName;

	/**
	 * ALL / SELF / DEPT / CUSTOM
	 */
	private String dataScope;

	/**
	 * 受保护角色不可删除
	 */
	private Boolean protectedRole;

	/**
	 * ACTIVE / DISABLED
	 */
	private String status;

	/**
	 * 已授权资源主键（写时展开后的快照）；详情接口才返回
	 */
	private List<Long> resourceIds;

	/**
	 * CUSTOM 明确选中的集合，详情接口返回；不隐式选择子节点。
	 */
	private List<Long> scopeOrganizationIds;
	private List<Long> scopeDepartmentIds;
}
