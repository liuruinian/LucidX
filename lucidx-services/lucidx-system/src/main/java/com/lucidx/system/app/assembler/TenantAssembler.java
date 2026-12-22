package com.lucidx.system.app.assembler;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.system.app.vo.TenantVO;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Tenant;

/**
 * 租户领域对象 → 视图对象 / 内部契约 DTO。
 *
 * <p>转换集中在一处，是为了让「对前端暴露哪些字段」与「对 auth 暴露哪些字段」成为可审阅的差异：
 * 前端不需要 {@code sessionVersion} 的实现细节，auth 必须拿到它。</p>
 */
public final class TenantAssembler {

	private TenantAssembler() {
	}

	public static TenantVO toVO(Tenant tenant) {
		return toVO(tenant, null);
	}

	public static TenantVO toVO(Tenant tenant, String packageName) {
		TenantVO vo = new TenantVO();
		vo.setId(tenant.getId());
		vo.setTenantCode(tenant.getTenantCode());
		vo.setTenantName(tenant.getTenantName());
		vo.setTenantType(tenant.getTenantType());
		vo.setIsolationMode(tenant.getIsolationMode());
		vo.setSchemaName(tenant.getSchemaName());
		vo.setDsKey(tenant.getDsKey());
		vo.setStatus(tenant.getStatus());
		vo.setExpireAt(tenant.getExpireAt());
		vo.setMaxUsers(tenant.getMaxUsers());
		vo.setSessionVersion(tenant.getSessionVersion());
		vo.setContactPerson(tenant.getContactPerson());
		vo.setContactPhone(tenant.getContactPhone());
		vo.setBoundDomain(tenant.getBoundDomain());
		vo.setPackageId(tenant.getPackageId());
		vo.setPackageName(packageName);
		return vo;
	}

	public static TenantInfoDTO toInfoDTO(TenantGateway.AccessSnapshot current) {
		return new TenantInfoDTO(current.tenantId(), current.tenantCode(), current.tenantName(),
			current.tenantType(), current.isolationMode(), current.schemaName(), current.dsKey(),
			current.status(), current.expireAt(), current.sessionVersion());
	}
}
