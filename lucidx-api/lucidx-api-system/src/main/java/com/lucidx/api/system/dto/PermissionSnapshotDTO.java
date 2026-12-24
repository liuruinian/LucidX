package com.lucidx.api.system.dto;

import java.util.List;

/**
 * 权限快照：签发 JWT 时内嵌的最终权限集合。
 *
 * <p>权限来自「用户角色 ∩ 企业权限池 ∩ 角色授权」，由 lucidx-system 一次算完；
 * auth 只负责塞进 claim，不做任何二次计算——两处算法一旦分叉，
 * 就会出现「接口放行但按钮不显示」这类难以定位的问题。</p>
 *
 * @param userId         用户主键
 * @param tenantId       所属租户
 * @param tenantCode     所属租户编码
 * @param roles          角色编码（形如 {@code ROLE_ADMIN}），已带前缀
 * @param permissions    权限标识，与资源树上的 {@code perms} 一致
 * @param sessionVersion 租户会话版本，随权限变更递增
 * @param userSessionVersion 用户会话版本，随单用户状态或绑定变更递增
 */
public record PermissionSnapshotDTO(
	Long userId,
	Long tenantId,
	String tenantCode,
	List<String> roles,
	List<String> permissions,
	Long sessionVersion,
	Long userSessionVersion
) {

	public PermissionSnapshotDTO(Long userId, Long tenantId, String tenantCode, List<String> roles,
			List<String> permissions, Long sessionVersion) {
		this(userId, tenantId, tenantCode, roles, permissions, sessionVersion, null);
	}

	public PermissionSnapshotDTO {
		roles = roles == null ? List.of() : List.copyOf(roles);
		permissions = permissions == null ? List.of() : List.copyOf(permissions);
	}

	public boolean hasPermission(String permission) {
		return this.permissions.contains(permission);
	}

	public long sessionVersionOrZero() {
		return this.sessionVersion == null ? 0L : this.sessionVersion;
	}

	public long userSessionVersionOrZero() {
		return this.userSessionVersion == null ? 0L : this.userSessionVersion;
	}
}
