package com.lucidx.system.app.service.support;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.domain.model.entity.User;

import org.springframework.stereotype.Component;

/** 在调用方的同一数据库快照内验证主体和操作，三种策略都遵循相同的授权上限。 */
@Component
public class PolicySubjects {
	private final TenantGateway tenants;

	private final UserGateway users;

	private final RoleGateway roles;

	private final TenantResourceGateway pools;

	private final InstalledResources installations;

	private final PolicySnapshotCache cache;

	public PolicySubjects(
		TenantGateway tenants,
		UserGateway users,
		RoleGateway roles,
		TenantResourceGateway pools,
		InstalledResources installations,
		PolicySnapshotCache cache
	) {
		this.tenants = tenants;
		this.users = users;
		this.roles = roles;
		this.pools = pools;
		this.installations = installations;
		this.cache = cache;
	}

	public <T> T resolve(
		long tenantId,
		long userId,
		Long version,
		String operation,
		Class<T> type,
		Function<Grants, T> compute
	) {
		if (tenantId <= 0 || userId <= 0 || version != null && version < 0) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "权限主体无效");
		}
		ErrorCode missing = version == null ? ErrorCode.NOT_FOUND : ErrorCode.FORBIDDEN;
		TenantGateway.PolicyTenant current = this.tenants.findForPolicy(tenantId)
			.orElseThrow(() -> new ServiceException(missing, "租户不存在"));
		Tenant tenant = current.tenant();
		if (!tenant.active() || tenant.expired(OffsetDateTime.now())) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "租户停用或到期");
		}
		if (version != null && tenant.getSessionVersion() != version) {
			throw new ServiceException(ErrorCode.SESSION_VERSION_MISMATCH, "权限已变更，请重新登录");
		}

		LxTenant context = LxTenant.of(tenantId, tenant.getTenantCode(), IsolationMode.ROW, tenant.getSessionVersion());
		PolicySnapshotCache.Key<T> key = new PolicySnapshotCache.Key<>(tenantId, userId,
			tenant.getSessionVersion(), operation, type);
		return TenantContextHolder.callWith(context, () -> {
			User user = this.users.findById(userId)
				.orElseThrow(() -> new ServiceException(missing, "用户不存在或不属于当前租户"));
			if (!user.active()) {
				throw new ServiceException(ErrorCode.FORBIDDEN, "用户已停用");
			}
			return this.cache.resolve(key, current.revision(), () -> compute.apply(grants(tenant, user)));
		});
	}

	private Grants grants(Tenant tenant, User user) {
		List<Role> active = this.roles.findByIds(this.users.findRoleIds(user.getId()))
			.stream()
			.filter(Role::active)
			.toList();
		List<Long> roleIds = active.stream().map(Role::getId).toList();
		Map<Long, Set<Long>> assigned = this.roles.grantsByRole(roleIds);
		Map<Long, String> allowed = allowedOperations(tenant);
		Map<Long, Set<String>> byRole = new HashMap<>();
		for (Role role : active) {
			Set<String> operations = assigned.getOrDefault(role.getId(), Set.of())
				.stream()
				.map(allowed::get)
				.filter(Objects::nonNull)
				.collect(Collectors.toUnmodifiableSet());
			byRole.put(role.getId(), operations);
		}
		return new Grants(tenant, user.sessionVersion(), active, Map.copyOf(byRole));
	}

	private Map<Long, String> allowedOperations(Tenant tenant) {
		Set<Long> pool = tenant.platform() ? Set.<Long>of() : this.pools.findResourceIds(tenant.getId());
		Map<Long, String> allowed = new HashMap<>();
		for (Resource resource : this.installations.activeModules()) {
			if (!resource.active() || resource.getPerms() == null) {
				continue;
			}
			if (!tenant.platform() && (resource.platformOnly() || !pool.contains(resource.getId()))) {
				continue;
			}
			allowed.put(resource.getId(), resource.getPerms());
		}
		return allowed;
	}

	public record Grants(Tenant tenant, long userSessionVersion, List<Role> roles,
			Map<Long, Set<String>> operations) {
		public List<Role> forOperation(String operation) {
			return this.roles.stream()
				.filter(role -> this.operations.get(role.getId()).contains(operation))
				.toList();
		}
	}
}
