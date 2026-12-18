package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemoteDataScopeService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

/**
 * 远端策略失败是错误，不返回 ALL 或伪造成功的空策略。
 */
public class RemoteDataScopeServiceFallbackFactory implements FallbackFactory<RemoteDataScopeService> {
    @Override
    public RemoteDataScopeService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return (tenantId, userId, version, permission) -> R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
    }
}
