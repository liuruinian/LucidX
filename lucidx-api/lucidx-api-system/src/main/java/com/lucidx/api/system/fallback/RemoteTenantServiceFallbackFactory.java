package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FallbackFactory;

/**
 * 租户契约兜底：失败关闭，绝不返回"假租户"。
 *
 * <p>认证路径上的兜底必须比正常路径更严格：返回一个空租户或 null 会让调用方
 * 继续往下走到签发令牌，等于把系统不可用变成"谁都能登录"。</p>
 *
 * <p>装配方式：调用方 {@code @Import(SystemApiFallbacks.class)}，不要依赖组件扫描——
 * 契约模块不在服务的扫描路径下，扫不到时会启动报"找不到 fallbackFactory"。</p>
 */
public class RemoteTenantServiceFallbackFactory implements FallbackFactory<RemoteTenantService> {

    @Override
    public RemoteTenantService create(Throwable cause) {
        String reason = RemoteCallFailures.describe(SystemApiConstants.SERVICE_NAME, cause);
        return new RemoteTenantService() {
            @Override
            public R<TenantInfoDTO> findByCode(String tenantCode) {
                return R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
            }

            @Override
            public R<TenantInfoDTO> findById(Long tenantId) {
                return R.fail(ErrorCode.REMOTE_CALL_FAILED, reason);
            }
        };
    }
}
