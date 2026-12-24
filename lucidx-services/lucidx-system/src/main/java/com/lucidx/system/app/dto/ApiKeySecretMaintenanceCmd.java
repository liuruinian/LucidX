package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.Data;

/** API-Key 主密钥维护批次入参。 */
@Data
public class ApiKeySecretMaintenanceCmd {

	@Min(value = 1, message = "批量大小必须至少为 1")
	@Max(value = 500, message = "批量大小不能超过 500")
	private int limit = 100;

	@Min(value = 0, message = "游标不能为负数")
	private long afterId;
}
