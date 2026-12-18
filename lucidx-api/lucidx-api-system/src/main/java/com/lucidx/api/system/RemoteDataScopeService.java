package com.lucidx.api.system;

import com.lucidx.api.system.fallback.RemoteDataScopeServiceFallbackFactory;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.DataScopePolicy;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 仅可信内部调用：主体、租户、版本与单一操作的策略一起返回，不传 SQL 或客户端范围。
 */
@FeignClient(name = SystemApiConstants.SERVICE_NAME, contextId = "remoteDataScopeService",
    path = SystemApiConstants.INTERNAL_PREFIX + "/data-scope", fallbackFactory = RemoteDataScopeServiceFallbackFactory.class)
public interface RemoteDataScopeService {
    @GetMapping("/snapshot")
    R<DataScopePolicy> loadSnapshot(@RequestParam("tenantId") Long tenantId,
                                    @RequestParam("userId") Long userId,
                                    @RequestParam("sessionVersion") Long sessionVersion,
                                    @RequestParam("permission") String permission);
}
