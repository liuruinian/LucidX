package com.lucidx.test.support.fixture.mapper;

import java.util.List;

/**
 * 违规夹具：跨租户查询漏标注 {@code @TenantIgnore}，平台视图会静默返回空集。
 */
public interface BadMapper {

    List<String> listByTenant(Long tenantId);
}
