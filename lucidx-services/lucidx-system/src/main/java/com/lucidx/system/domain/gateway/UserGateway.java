package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserAuth;
import org.jspecify.annotations.Nullable;

/**
 * 用户持久化端口。
 *
 * <p>普通增删改查都在「当前租户」内完成：调用方必须已在 {@code TenantContextHolder} 里，
 * 否则租户拦截器会直接抛 {@code TENANT_REQUIRED}，而不是静默查全表。</p>
 *
 * <p>两个 {@code findAuth*} 是显式跨租户查询（登录链路没有租户上下文），
 * Mapper 上用 {@code @TenantIgnore(CROSS_TENANT_QUERY)} 声明。</p>
 */
public interface UserGateway {

	/** 管理页投影只包含展示列，不读取认证凭据。 */
	record PageItem(Long id, String username, @Nullable String nickname, @Nullable String email,
			@Nullable String mobile, String status, String tenantCode, String tenantName) {
		@Override
		public String toString() {
			return "UserPageItem[id=" + this.id + "]";
		}
	}

	record Quota(long used, @Nullable Integer maximum) {
	}

	record AssignedRole(Long id, String roleCode, String roleName, String status) {
	}

	PageResult<PageItem> managementPage(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection);

	default PageResult<PageItem> managementPage(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize) {
		return managementPage(keyword, status, pageNum, pageSize, null, null);
	}

	Quota accountQuota(boolean lock);

	List<AssignedRole> assignedRoles(long userId);

	Optional<User> findById(long userId);

	/**
	 * 按主键 + 归属租户精确查询：平台全租户视图下绑定用户时也不能跨租户
	 */
	Optional<User> findByIdAndTenant(long userId, long tenantId);

	Optional<User> findByUsername(String username);

	boolean existsByUsername(String username);

	PageResult<User> page(String keyword, String status, int pageNum, int pageSize);

	void insert(User user);

	void update(User user);

	void updatePassword(long userId, String passwordHash);

	long userSessionVersion(long userId);

	void bumpUserSessionVersion(long userId);

	/**
	 * 物理删除用户，并清理其角色绑定关系
	 */
	void deleteById(long userId);

	/**
	 * 登录：企业编码 + 用户名唯一确定用户，跨租户
	 */
	Optional<UserAuth> findAuthByTenantCode(String tenantCode, String username);

	/**
	 * 刷新令牌/会话核对：按主键跨租户取认证投影
	 */
	Optional<UserAuth> findAuthById(long userId);

	List<Long> findRoleIds(long userId);

	/**
	 * 在用户锁内核对原始角色集合，只在发生变化时替换并返回 true。
	 */
	boolean replaceRoles(long userId, List<Long> roleIds, @Nullable List<Long> expectedRoleIds);
}
