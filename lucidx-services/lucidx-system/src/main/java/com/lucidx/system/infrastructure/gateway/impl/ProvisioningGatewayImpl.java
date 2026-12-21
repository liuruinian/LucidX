package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.ProvisioningGateway;
import com.lucidx.system.domain.model.entity.ProvisionedTenant;
import com.lucidx.system.domain.model.entity.ProvisioningRecord;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(propagation = Propagation.MANDATORY)
public class ProvisioningGatewayImpl implements ProvisioningGateway {
	private final JdbcTemplate sql;

	public ProvisioningGatewayImpl(JdbcTemplate sql) {
		this.sql = sql;
	}

	@Override
	public Optional<ProvisioningRecord> lockRequest(UUID requestId) {
		long tenant = TenantContextHolder.tenantId();
		// 空记录也要串行化。锁哈希相撞只影响等待时间，结果始终通过完整 UUID 和租户匹配。
		this.sql.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, ?))", Object.class,
				requestId.toString(), tenant);
		List<ProvisioningRecord> records = this.sql.query("""
			select * from lx_tenant_provisioning where tenant_id = ? and request_id = ?
			""", (row, index) -> new ProvisioningRecord(
			requestId,
			row.getLong("owner_user_id"),
			row.getString("request_proof"),
			new ProvisionedTenant(
				row.getLong("provisioned_tenant_id"),
				row.getLong("organization_id"),
				row.getLong("department_id"),
				row.getLong("administrator_id"),
				row.getLong("role_id"),
				row.getLong("package_id")
			)
		), tenant, requestId);
		return records.stream().findFirst();
	}

	@Override
	public void lockPackage(long packageId) {
		List<Long> ids = this.sql.queryForList("select id from lx_sys_product_package where id = ? for share",
				Long.class, packageId);
		if (ids.isEmpty()) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在");
		}
	}

	@Override
	public void complete(ProvisioningRecord record) {
		ProvisionedTenant result = record.result();
		String actor = Long.toString(record.operatorId());
		int count = this.sql.update("""
			insert into lx_tenant_provisioning (
			\s\stenant_id, request_id, owner_user_id, request_proof, provisioned_tenant_id, organization_id,
			\s\sdepartment_id, administrator_id, role_id, package_id, created_by, updated_by
			) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""",
			TenantContextHolder.tenantId(), record.requestId(), record.operatorId(), record.requestProof(),
			result.tenantId(), result.organizationId(), result.departmentId(), result.administratorId(),
			result.roleId(), result.packageId(), actor, actor
		);
		if (count != 1) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "开通结果未持久化");
		}
	}
}
