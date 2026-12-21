package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;

import lombok.Data;

/**
 * 企业权限池授权入参（勾选节点，服务端写时展开）。
 */
@Data
public class TenantResourcePoolCmd {

	@NotNull(message = "资源列表不能为 null；清空池子请传空数组")
	private List<Long> resourceIds;
}
