package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 用户角色绑定入参。
 *
 * <p>覆盖式语义：请求体里的列表就是最终绑定结果，空列表表示解绑全部。
 * 这样前端不需要算差集，也避免"先加后减"两条请求之间出现越权窗口。</p>
 */
@Data
public class UserRoleCmd {

	@NotNull(message = "角色列表不能为 null；解绑请传空数组")
	@Size(max = 2000)
	private List<@NotNull @Positive Long> roleIds;

	/** 新版页面回传打开弹窗时的绑定集合，旧调用方仍可省略。 */
	@Size(max = 2000)
	private @Nullable List<@NotNull @Positive Long> expectedRoleIds;
}
