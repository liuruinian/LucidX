package com.lucidx.system.app.dto;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 修改租户入参。
 *
 * <p>只开放「名称 / 有效期 / 人数上限 / 联系人信息」：编码是 JWT 与缓存 key 的前缀，改动等于换身份；
 * 类型与隔离模式涉及物理落点，属于迁移动作；产品包绑定走独立接口以保证同步权限池。</p>
 */
@Data
public class TenantUpdateCmd {

	@NotNull(message = "租户主键不能为空")
	private Long id;

	@Size(max = 96)
	private @Nullable String expectedRevision;

	@Size(max = 128, message = "租户名称不超过 128 字符")
	private String tenantName;

	private OffsetDateTime expireAt;

	@Min(value = 1, message = "人数上限必须大于 0")
	private Integer maxUsers;

	@Size(max = 64, message = "联系人不超过 64 字符")
	private String contactPerson;

	@Size(max = 32, message = "联系电话不超过 32 字符")
	private String contactPhone;

	@Size(max = 128, message = "绑定域名不超过 128 字符")
	private String boundDomain;
}
