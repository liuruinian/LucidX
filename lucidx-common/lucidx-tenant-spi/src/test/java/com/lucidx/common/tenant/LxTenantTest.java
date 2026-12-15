package com.lucidx.common.tenant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("租户身份")
class LxTenantTest {

    @Test
    @DisplayName("tenantId / tenantCode 缺失直接失败")
    void shouldRejectMissingIdentity() {
        assertThatThrownBy(() -> LxTenant.of(null, "a", IsolationMode.ROW, 0L))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> LxTenant.of(1L, "  ", IsolationMode.ROW, 0L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("隔离模式为 null 时回落 ROW")
    void shouldFallbackToRowIsolation() {
        LxTenant tenant = LxTenant.of(1L, "tenant-a", null, 0L);

        assertThat(tenant.isolation()).isEqualTo(IsolationMode.ROW);
    }

    @Test
    @DisplayName("平台视图只读，普通租户可写")
    void platformWideShouldBeReadOnly() {
        assertThat(LxTenant.platformWide(9L, "platform", 0L).allowsWrite()).isFalse();
        assertThat(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L).allowsWrite()).isTrue();
    }

    @Test
    @DisplayName("超管代入：身份收敛到目标企业，且记录真实操作者")
    void actingAsShouldTargetTenantAndKeepActor() {
        LxTenant target = LxTenant.of(2L, "tenant-b", IsolationMode.ROW, 7L);

        LxTenant acting = LxTenant.actingAs(target, "admin");

        assertThat(acting.tenantId()).isEqualTo(2L);
        assertThat(acting.tenantCode()).isEqualTo("tenant-b");
        assertThat(acting.actingBy()).isEqualTo("admin");
        assertThat(acting.platformWide()).isFalse();
        assertThat(acting.allowsWrite()).isTrue();
        assertThat(acting.sessionVersion()).isEqualTo(7L);
    }

    @Test
    @DisplayName("隔离模式解析：忽略大小写，未知值失败")
    void isolationModeShouldParse() {
        assertThat(IsolationMode.fromCode("schema")).isEqualTo(IsolationMode.SCHEMA);
        assertThat(IsolationMode.fromCode(null)).isEqualTo(IsolationMode.ROW);
        assertThatThrownBy(() -> IsolationMode.fromCode("TENANT")).isInstanceOf(IllegalArgumentException.class);
    }
}
