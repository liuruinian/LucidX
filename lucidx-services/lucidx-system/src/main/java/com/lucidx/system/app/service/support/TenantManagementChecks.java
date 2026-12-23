package com.lucidx.system.app.service.support;

import java.util.ArrayList;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.domain.model.entity.Tenant;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Component;

/** 复用同一组管理数据进行页面预检和写事务内复查，禁止级联删除租户业务数据。 */
@Component
public class TenantManagementChecks {
	private final TenantGateway tenants;
	private final OrganizationGateway organizations;

	public TenantManagementChecks(TenantGateway tenants, OrganizationGateway organizations) {
		this.tenants = tenants;
		this.organizations = organizations;
	}

	public TenantGateway.Usage usage(long tenantId, @Nullable String expectedRevision) {
		TenantGateway.Usage usage = this.tenants.usage(List.of(tenantId)).stream().findFirst()
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在或已删除"));
		if (expectedRevision != null && !expectedRevision.equals(usage.revision())) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户资料或权限已变化，请重新加载后核对");
		}
		return usage;
	}

	public List<String> blockers(Tenant tenant) {
		if (tenant.platform()) {
			return List.of("平台租户不允许删除");
		}
		List<String> reasons = new ArrayList<>();
		if (tenant.getPackageId() != null) {
			reasons.add("已绑定产品包，请先解绑");
		}
		List<OrganizationReference> references = this.organizations.listByTenant(tenant.getId());
		if (!references.isEmpty()) {
			reasons.add("仍包含组织（" + references.getFirst().name() + "）");
		}
		List<String> dependencies = this.tenants.dependencies(tenant.getId());
		if (!dependencies.isEmpty()) {
			reasons.add("仍有关联数据（" + String.join("、", dependencies) + "）");
		}
		return List.copyOf(reasons);
	}
}
