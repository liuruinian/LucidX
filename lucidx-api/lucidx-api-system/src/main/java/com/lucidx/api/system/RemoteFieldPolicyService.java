package com.lucidx.api.system;

import com.lucidx.api.system.fallback.RemoteFieldPolicyServiceFallbackFactory;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.FieldPolicySnapshot;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 内部字段策略契约，不接受字段表达式、目标账号或浏览器自报的授权结果。
 */
@FeignClient(name = SystemApiConstants.SERVICE_NAME, contextId = "remoteFieldPolicyService",
    path = SystemApiConstants.INTERNAL_PREFIX + "/field-policy", fallbackFactory = RemoteFieldPolicyServiceFallbackFactory.class)
public interface RemoteFieldPolicyService {
    @GetMapping("/snapshot")
    R<FieldPolicySnapshot> loadSnapshot(@RequestParam("tenantId") Long tenantId, @RequestParam("userId") Long userId,
                                        @RequestParam("sessionVersion") Long sessionVersion, @RequestParam("operation") String operation);
}
