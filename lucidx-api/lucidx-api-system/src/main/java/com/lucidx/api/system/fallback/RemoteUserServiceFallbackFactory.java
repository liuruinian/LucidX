package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

/**
 * 用户契约兜底：失败关闭。
 *
 * <p>这里如果返回一个"看起来正常"的用户快照，等于绕过密码校验；
 * 因此只返回 {@code REMOTE_CALL_FAILED}，由 auth 统一转成 503/401。</p>
 *
 * <p>装配方式：调用方 {@code @Import(SystemApiFallbacks.class)}。</p>
 */
public class RemoteUserServiceFallbackFactory implements FallbackFactory<RemoteUserService> {

    @Override
    public RemoteUserService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return new RemoteUserService() {
            @Override
            public R<Long> resolveOidc(OidcIdentity identity) {
                return R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
            }

            @Override
            public R<UserAuthSnapshotDTO> findForAuthentication(String tenantCode, String username) {
                return R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
            }

            @Override
            public R<UserAuthSnapshotDTO> findById(Long userId) {
                return R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
            }
        };
    }
}
