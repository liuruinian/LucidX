package com.lucidx.system.infrastructure.gateway.impl;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserAuth;
import com.lucidx.system.infrastructure.dataobject.RoleDO;
import com.lucidx.system.infrastructure.dataobject.UserAuthRow;
import com.lucidx.system.infrastructure.dataobject.UserDO;
import com.lucidx.system.infrastructure.mapper.OidcBindingMapper;
import com.lucidx.system.infrastructure.mapper.RoleMapper;
import com.lucidx.system.infrastructure.mapper.UserMapper;
import com.lucidx.system.infrastructure.mapper.UserRoleMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户持久化适配器。
 *
 * <p>关系表（{@code lx_sys_user_role}）没有租户列，因此所有绑定操作都先 {@link #findById} 一次：
 * 这条查询会被租户拦截器过滤，查不到说明"不是你家的用户"，直接拒绝。
 * 少了这一步，知道 userId 就能改别家的角色绑定。</p>
 */
@Component
public class UserGatewayImpl implements UserGateway {

	private final UserMapper userMapper;

	private final RoleMapper roleMapper;

	private final UserRoleMapper userRoleMapper;

	private final OidcBindingMapper oidcBindingMapper;

	public UserGatewayImpl(
		UserMapper userMapper,
		RoleMapper roleMapper,
		UserRoleMapper userRoleMapper,
		OidcBindingMapper oidcBindingMapper
	) {
		this.userMapper = userMapper;
		this.roleMapper = roleMapper;
		this.userRoleMapper = userRoleMapper;
		this.oidcBindingMapper = oidcBindingMapper;
	}

	@Override
	public PageResult<PageItem> managementPage(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection) {
		Page<PageItem> page = new Page<>(pageNum, pageSize);
		// PostgreSQL LIKE 默认以反斜杠转义。搜索框只接受普通文本，用户名中的下划线也应按字面匹配。
		String pattern = keyword == null || keyword.isBlank() ? null
				: "%" + keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		String state = status == null || status.isBlank() ? null : status;
		List<PageItem> items = this.userMapper.managementPage(page, pattern, state,
				TenantContextHolder.require().platformWide(),
				orderBy == null ? null : orderBy.trim().toLowerCase(java.util.Locale.ROOT),
				"DESC".equalsIgnoreCase(orderDirection));
		return PageResult.of(items, page.getTotal(), pageNum, pageSize);
	}

	@Override
	public Quota accountQuota(boolean lock) {
		if (!TenantContextHolder.require().allowsWrite()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
		}
		// 等待同租户前一次创建提交后再发起计数查询，防止并发占用最后一个名额。
		Integer limit = this.userMapper.accountLimit(TenantContextHolder.tenantId(), lock);
		if (limit == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "当前租户不存在");
		}
		long used = this.userMapper.selectCount(Wrappers.<UserDO>lambdaQuery());
		return new Quota(used, limit == 0 ? null : limit);
	}

	@Override
	public List<AssignedRole> assignedRoles(long userId) {
		requireVisibleUser(userId);
		return List.copyOf(this.userRoleMapper.assignedRoles(userId));
	}

	@Override
	public Optional<User> findById(long userId) {
		return Optional.ofNullable(this.userMapper.selectById(userId)).map(UserConverter::toDomain);
	}

	@Override
	public Optional<User> findByIdAndTenant(long userId, long tenantId) {
		return Optional.ofNullable(this.userMapper.selectByIdAndTenant(userId, tenantId))
			.map(UserConverter::toDomain);
	}

	@Override
	public Optional<User> findByUsername(String username) {
		if (username == null || username.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(this.userMapper.selectOne(Wrappers.<UserDO>lambdaQuery()
			.eq(UserDO::getUsername, username)
			.last("limit 1"))).map(UserConverter::toDomain);
	}

	@Override
	public boolean existsByUsername(String username) {
		return this.userMapper.exists(Wrappers.<UserDO>lambdaQuery().eq(UserDO::getUsername, username));
	}

	@Override
	public PageResult<User> page(String keyword, String status, int pageNum, int pageSize) {
		Page<UserDO> page = this.userMapper.selectPage(new Page<>(pageNum, pageSize),
			Wrappers.<UserDO>lambdaQuery()
				// 大小写不敏感搜索：{0} 是参数占位符，不拼接字符串
				.and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
					.apply("lower(username) like lower({0})", "%" + keyword + "%")
					.or()
					.apply("lower(nickname) like lower({0})", "%" + keyword + "%"))
				.eq(status != null && !status.isBlank(), UserDO::getStatus, status)
				.orderByDesc(UserDO::getCreatedAt)
				.orderByDesc(UserDO::getId));
		List<User> records = page.getRecords().stream().map(UserConverter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	@Override
	public void insert(User user) {
		try {
			this.userMapper.insert(UserConverter.toDataObject(user));
		}
		catch (DuplicateKeyException failure) {
			// 唯一索引是 (tenant_id, username) 的部分索引：同租户重名被拒，跨租户可同名
			throw new ServiceException(ErrorCode.CONFLICT, "用户名已存在: " + user.getUsername(), failure);
		}
	}

	@Override
	public void update(User user) {
		UserDO patch = new UserDO();
		int rows = this.userMapper.update(patch, Wrappers.<UserDO>lambdaUpdate()
			.eq(UserDO::getId, user.getId())
			.set(UserDO::getNickname, user.getNickname())
			.set(UserDO::getEmail, user.getEmail())
			.set(UserDO::getMobile, user.getMobile())
			.set(UserDO::getStatus, user.getStatus()));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户");
		}
	}

	@Override
	public void updatePassword(long userId, String passwordHash) {
		int rows = this.userMapper.update(new UserDO(), Wrappers.<UserDO>lambdaUpdate()
			.eq(UserDO::getId, userId)
			.set(UserDO::getPasswordHash, passwordHash));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
		}
	}

	@Override
	public long userSessionVersion(long userId) {
		Long version = this.userMapper.selectUserSessionVersion(userId);
		if (version == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
		}
		return version;
	}

	@Override
	public void bumpUserSessionVersion(long userId) {
		if (this.userMapper.bumpUserSessionVersion(userId) != 1) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
		}
	}

	@Override
	@Transactional
	public void deleteById(long userId) {
		int rows = this.userMapper.deleteById(userId);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
		}
		this.userRoleMapper.deleteByUserId(userId);
		this.oidcBindingMapper.deleteByUser(com.lucidx.common.tenant.TenantContextHolder.require().tenantId(), userId);
	}

	@Override
	public Optional<UserAuth> findAuthByTenantCode(String tenantCode, String username) {
		if (tenantCode == null || tenantCode.isBlank() || username == null || username.isBlank()) {
			return Optional.empty();
		}
		UserAuthRow row = this.userMapper.selectAuthByTenantCode(tenantCode, username);
		return Optional.ofNullable(row).map(UserConverter::toAuth);
	}

	@Override
	public Optional<UserAuth> findAuthById(long userId) {
		return Optional.ofNullable(this.userMapper.selectAuthById(userId)).map(UserConverter::toAuth);
	}

	@Override
	public List<Long> findRoleIds(long userId) {
		requireVisibleUser(userId);
		return this.userRoleMapper.selectRoleIds(userId);
	}

	@Override
	@Transactional
	public boolean replaceRoles(long userId, List<Long> roleIds, @Nullable List<Long> expectedRoleIds) {
		if (!TenantContextHolder.require().allowsWrite()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
		}
		if (roleIds == null || roleIds.size() > 2_000 || roleIds.stream().anyMatch(id -> id == null || id <= 0)) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "角色列表无效");
		}

		// 关系表没有租户列。先锁定同租户的两端，避免并发删除或两次覆盖交错留下越权绑定。
		LambdaQueryWrapper<UserDO> user = Wrappers.<UserDO>lambdaQuery()
			.select(UserDO::getId)
			.eq(UserDO::getId, userId)
			.last("FOR UPDATE");
		if (this.userMapper.selectOne(user) == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户");
		}
		Set<Long> existing = new LinkedHashSet<>(this.userRoleMapper.selectRoleIds(userId));
		if (expectedRoleIds != null && !existing.equals(new LinkedHashSet<>(expectedRoleIds))) {
			throw new ServiceException(ErrorCode.CONFLICT, "该用户的角色已变化，请重新加载后核对");
		}
		Set<Long> unique = new LinkedHashSet<>(roleIds);
		if (existing.equals(unique)) {
			return false;
		}
		if (!unique.isEmpty()) {
			LambdaQueryWrapper<RoleDO> selected = Wrappers.<RoleDO>lambdaQuery()
				.select(RoleDO::getId, RoleDO::getStatus)
				.in(RoleDO::getId, unique)
				.orderByAsc(RoleDO::getId)
				.last("FOR UPDATE");
			List<RoleDO> eligible = this.roleMapper.selectList(selected);
			if (eligible.size() != unique.size()) {
				throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户");
			}
			if (eligible.stream().anyMatch(role ->
					!existing.contains(role.getId()) && !"ACTIVE".equals(role.getStatus()))) {
				throw new ServiceException(ErrorCode.OPERATION_REJECTED, "不能绑定已停用的角色");
			}
		}

		this.userRoleMapper.deleteByUserId(userId);
		if (!unique.isEmpty()) {
			this.userRoleMapper.insertBatch(userId, List.copyOf(unique));
		}
		return true;
	}

	private void requireVisibleUser(long userId) {
		if (findById(userId).isEmpty()) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
		}
	}
}
