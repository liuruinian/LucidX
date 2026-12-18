package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemoteFieldPolicyService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

/**
 * 无法取得字段策略是错误，不能伪造成功的原文权限或降级可写。
 */
public class RemoteFieldPolicyServiceFallbackFactory implements FallbackFactory<RemoteFieldPolicyService> {
    @Override
    public RemoteFieldPolicyService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return (tenantId, userId, version, operation) -> R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
    }
}
