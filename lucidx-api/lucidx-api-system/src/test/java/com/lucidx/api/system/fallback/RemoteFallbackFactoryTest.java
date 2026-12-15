package com.lucidx.api.system.fallback;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 兜底必须「失败关闭」：返回失败响应，而不是空对象或 null。
 *
 * <p>空对象会让认证链路以为查到了数据，从而出现"系统挂了但仍能登录"或
 * "登录成功但没有任何权限"两种最难排查的线上状态。</p>
 */
@DisplayName("远程契约兜底")
class RemoteFallbackFactoryTest {

    private static final RuntimeException CAUSE = new RuntimeException("connect timed out");

    @Test
    @DisplayName("租户兜底：两条查询都返回 REMOTE_CALL_FAILED")
    void tenantFallbackShouldFailClosed() {
        RemoteTenantService fallback = new RemoteTenantServiceFallbackFactory().create(CAUSE);

        assertFailed(fallback.findByCode("T001"));
        assertFailed(fallback.findById(1L));
    }

    @Test
    @DisplayName("用户兜底：绝不返回可用的用户快照")
    void userFallbackShouldFailClosed() {
        RemoteUserService fallback = new RemoteUserServiceFallbackFactory().create(CAUSE);

        assertFailed(fallback.findForAuthentication("T001", "alice"));
        assertFailed(fallback.findById(1L));
    }

    @Test
    @DisplayName("权限兜底：绝不返回空权限集合冒充成功")
    void permissionFallbackShouldFailClosed() {
        RemotePermissionService fallback = new RemotePermissionServiceFallbackFactory().create(CAUSE);

        R<com.lucidx.api.system.dto.PermissionSnapshotDTO> result = fallback.loadSnapshot(1L, 2L);

        assertFailed(result);
        assertThat(result.data()).isNull();
    }

    @Test
    @DisplayName("提示信息只说服务名与异常类型，不泄露堆栈")
    void messageShouldNotLeakStackTrace() {
        R<Object> result = (R<Object>) (R<?>) new RemoteTenantServiceFallbackFactory()
                .create(CAUSE).findByCode("T001");

        assertThat(result.msg())
                .contains("lucidx-system")
                .contains("RuntimeException")
                .doesNotContain("at com.")
                .doesNotContain("\n");
    }

    private static void assertFailed(R<?> result) {
        assertThat(result.isSuccess()).isFalse();
        assertThat(result.code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
        assertThat(result.msg()).isNotBlank();
    }
}
