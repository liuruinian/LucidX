package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 站内信分页与类型/已读状态筛选。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class InboxPageQuery extends PageQuery {
	private String keyword;

	private String notificationType;

	private String readStatus = "ALL";
}
