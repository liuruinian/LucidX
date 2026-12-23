package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Pattern;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 租户分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TenantPageQuery extends PageQuery {

	private static final long serialVersionUID = 1L;

	/**
	 * 按原文匹配编码、名称或联系人
	 */
	private String keyword;

	/**
	 * ACTIVE / DISABLED
	 */
	@Pattern(regexp = "ACTIVE|DISABLED|", message = "租户状态应为 ACTIVE 或 DISABLED")
	private String status;

	/** 有效期独立于启停状态，空值查询全部。 */
	@Pattern(regexp = "EXPIRED|EXPIRING|UNLIMITED|", message = "无效的有效期筛选条件")
	private String validity;
}
