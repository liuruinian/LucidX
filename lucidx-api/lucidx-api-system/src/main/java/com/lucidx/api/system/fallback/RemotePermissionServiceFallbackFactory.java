package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

/**
 * 权限契约兜底：失败关闭。
 *
 * <p>兜底返回空权限集合比抛错更危险——用户会以"登录成功但什么都不能做"的状态进入系统，
 * 前端只能看到一堆 403，运维却无法从错误码判断是服务挂了。</p>
 *
 * <p>装配方式：调用方 {@code @Import(SystemApiFallbacks.class)}。</p>
 */
public class RemotePermissionServiceFallbackFactory implements FallbackFactory<RemotePermissionService> {

    @Override
    public RemotePermissionService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return (tenantId, userId) -> R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
    }
}
