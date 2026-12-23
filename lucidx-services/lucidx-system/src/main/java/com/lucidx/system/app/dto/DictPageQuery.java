package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典项分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DictPageQuery extends PageQuery {

	private static final long serialVersionUID = 1L;

	@Pattern(regexp = "[a-z][a-z0-9_]{2,63}|", message = "字典类型编码无效")
	private String typeCode;

	/**
	 * 模糊匹配标签或值
	 */
	@Size(max = 1024)
	private String keyword;

	/**
	 * ACTIVE / DISABLED
	 */
	@Pattern(regexp = "ACTIVE|DISABLED|", message = "字典状态无效")
	private String status;
}
