package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 文件分页与关键字、媒体类型筛选。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FilePageQuery extends PageQuery {
	private String keyword;

	private String mediaType;
}
