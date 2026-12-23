package com.lucidx.system.app.service.support;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.ResourceAssembler;
import com.lucidx.system.app.vo.RoleGrantVO;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.ResourceRef;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.domain.service.ResourceTreeExpander;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;

/** 统一角色授权目录、预览及保存的租户边界。调用方先校验角色归属。 */
@Service
public class RoleGrantPolicy {

	private static final int MAX_RESOURCES = 2000;

	private final ResourceGateway resources;
	private final TenantGateway tenants;
	private final TenantResourceGateway pools;

	public RoleGrantPolicy(ResourceGateway resources, TenantGateway tenants, TenantResourceGateway pools) {
		this.resources = resources;
		this.tenants = tenants;
		this.pools = pools;
	}

	public RoleGrantVO view(long roleId, Set<Long> existing) {
		LxTenant context = TenantContextHolder.require();
		List<Resource> all = this.resources.findAllNodes();
		boolean readOnly = context.platformWide();
		Set<Long> selectable = readOnly ? Set.of() : allowed(all, context);
		// 全租户总览只展示角色已有授权。企业目录中的路径节点不进入可授集合。
		Set<Long> included = withParents(all, readOnly ? existing : selectable);
		List<Resource> visible = all.stream().filter(node -> included.contains(node.getId())).toList();
		return new RoleGrantVO(roleId, readOnly, List.copyOf(existing), List.copyOf(selectable),
			ResourceAssembler.buildTree(visible));
	}

	public Set<Long> resolve(List<Long> selected, @Nullable List<Long> expected, Set<Long> existing) {
		LxTenant context = TenantContextHolder.require();
		if (context.platformWide()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读");
		}
		if (expected != null && !existing.equals(new HashSet<>(expected))) {
			throw new ServiceException(ErrorCode.CONFLICT, "角色授权已变化，请重新加载后核对");
		}
		List<Resource> all = this.resources.findAllNodes();
		Set<Long> available = allowed(all, context);
		Set<Long> target = new LinkedHashSet<>(selected);
		requireAllowed(available, target);
		if (expected == null) {
			List<ResourceRef> refs = all.stream()
				.map(node -> new ResourceRef(node.getId(), node.getParentId(),
					node.getResourceType(), node.getStatus()))
				.toList();
			target = ResourceTreeExpander.expand(refs, selected);
			requireAllowed(available, target);
		}
		return Set.copyOf(target);
	}

	private Set<Long> allowed(List<Resource> all, LxTenant context) {
		Tenant tenant = this.tenants.findById(context.tenantId())
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在"));
		Set<Long> pool = tenant.platform() ? Set.of() : this.pools.findResourceIds(context.tenantId());
		Set<Long> ids = new LinkedHashSet<>();
		for (Resource node : all) {
			if (tenant.platform() || ("T".equals(node.getScope()) && pool.contains(node.getId()))) {
				ids.add(node.getId());
			}
		}
		return ids;
	}

	private void requireAllowed(Set<Long> allowed, Set<Long> selected) {
		if (selected.size() > MAX_RESOURCES) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "单角色授权资源数超过上限 " + MAX_RESOURCES);
		}
		if (!allowed.containsAll(selected)) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "包含不存在或超出当前租户权限池的资源，请重新核对");
		}
	}

	private Set<Long> withParents(List<Resource> all, Set<Long> ids) {
		Map<Long, Resource> byId = all.stream().collect(Collectors.toMap(Resource::getId, Function.identity()));
		Set<Long> included = new HashSet<>();
		for (Long id : ids) {
			Resource node = byId.get(id);
			while (node != null && included.add(node.getId())) {
				node = byId.get(node.getParentId());
			}
		}
		return included;
	}
}
