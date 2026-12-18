package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemoteAuditService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

public class RemoteAuditServiceFallbackFactory implements FallbackFactory<RemoteAuditService> {
    @Override
    public RemoteAuditService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return (source, events) -> R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
    }
}
