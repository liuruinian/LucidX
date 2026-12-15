package com.lucidx.test.support.fixture.mapper;

import com.lucidx.common.tenant.TenantIgnore;

import java.util.List;

/**
 * 合规夹具：跨租户查询显式标注了原因。
 */
public interface GoodMapper {

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    List<String> listByTenant(Long tenantId);
}
