package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 角色授权入参。旧版仅传资源节点，服务端写时展开子树。
 *
 * <p>提供原授权集合时，目标为逐项勾选的精确快照。预览与保存均校验
 * 快照基线、资源归属和权限池，避免重放历史父节点时自动获得新权限。</p>
 */
@Data
public class RoleResourceCmd {

	@Size(max = 2000)
	private @Nullable List<@NotNull @Positive Long> resourceIds;

	/** 不复用旧字段，避免灰度期旧服务把精确目标误作子树根。 */
	@Size(max = 2000)
	private @Nullable List<@NotNull @Positive Long> targetResourceIds;

	@Size(max = 2000)
	private @Nullable List<@NotNull @Positive Long> expectedResourceIds;

	@AssertTrue(message = "请单独提交子树节点，或同时提供原授权和目标授权。清空授权请传空数组")
	public boolean isSelectionValid() {
		if (this.resourceIds != null) {
			return this.targetResourceIds == null && this.expectedResourceIds == null;
		}
		return this.targetResourceIds != null && this.expectedResourceIds != null;
	}
}
