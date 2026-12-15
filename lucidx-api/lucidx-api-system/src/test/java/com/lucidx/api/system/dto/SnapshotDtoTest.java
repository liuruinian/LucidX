package com.lucidx.api.system.dto;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantDescriptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 跨服务 DTO 的语义验收：状态判定、隔离模式映射、不可变性与 JSON 往返。
 */
@DisplayName("系统契约 DTO")
class SnapshotDtoTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 14, 10, 0, 0, 0, ZoneOffset.ofHours(8));

    @Test
    @DisplayName("可用性 = 状态生效 且 未过期")
    void usabilityShouldRequireActiveAndNotExpired() {
        assertThat(tenant(null, "ACTIVE", NOW.plusDays(1)).usable(NOW)).isTrue();
        assertThat(tenant(null, "ACTIVE", null).usable(NOW)).as("未设置到期即长期有效").isTrue();
        assertThat(tenant(null, "DISABLED", NOW.plusDays(1)).usable(NOW)).isFalse();
        assertThat(tenant(null, "ACTIVE", NOW).usable(NOW)).as("恰好到期算过期").isFalse();
        assertThat(tenant(null, "ACTIVE", NOW.minusSeconds(1)).usable(NOW)).isFalse();
    }

    @Test
    @DisplayName("平台租户判定与大小写无关")
    void platformFlagShouldIgnoreCase() {
        assertThat(withTenantType("PLATFORM").platform()).isTrue();
        assertThat(withTenantType("platform").platform()).isTrue();
        assertThat(withTenantType("ENTERPRISE").platform()).isFalse();
    }

    @Test
    @DisplayName("隔离模式映射：为空回落 ROW，SCHEMA 带上 schema 名")
    void isolationModeShouldMapToDescriptor() {
        TenantDescriptor row = tenant(null, "ACTIVE", null).toDescriptor();
        assertThat(row.isolation()).isEqualTo(IsolationMode.ROW);
        assertThat(row.hasSchema()).isFalse();

        TenantDescriptor schema = new TenantInfoDTO(9L, "T009", "九号", "ENTERPRISE", "schema",
                "lx_t009", null, "ACTIVE", null, 3L).toDescriptor();
        assertThat(schema.isolation()).isEqualTo(IsolationMode.SCHEMA);
        assertThat(schema.schemaName()).isEqualTo("lx_t009");
        assertThat(schema).isNotSameAs(row);
    }

    @Test
    @DisplayName("未知隔离模式必须抛错，不能静默按 ROW 处理")
    void unknownIsolationModeShouldFailFast() {
        assertThatThrownBy(() -> tenant("BROKEN", "ACTIVE", null).toDescriptor())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("BROKEN");
    }

    @Test
    @DisplayName("会话版本缺失按 0 处理")
    void missingSessionVersionShouldFallBackToZero() {
        assertThat(new TenantInfoDTO(1L, "T", "T", "ENTERPRISE", "ROW", null, null, "ACTIVE", null, null)
                .sessionVersionOrZero()).isZero();
        assertThat(new PermissionSnapshotDTO(1L, 1L, "T", null, null, null).sessionVersionOrZero()).isZero();
    }

    @Test
    @DisplayName("权限快照不可变：外部 List 改不动内部状态")
    void permissionSnapshotShouldBeImmutable() {
        List<String> roles = new ArrayList<>(List.of("ROLE_ADMIN"));
        PermissionSnapshotDTO snapshot = new PermissionSnapshotDTO(1L, 2L, "T", roles, null, 1L);

        roles.add("ROLE_HACK");

        assertThat(snapshot.roles()).containsExactly("ROLE_ADMIN");
        assertThat(snapshot.permissions()).isEmpty();
        assertThat(snapshot.hasPermission("system:user:list")).isFalse();
        assertThatThrownBy(() -> snapshot.roles().add("ROLE_X"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("用户快照 toString 不泄露密码哈希")
    void userSnapshotToStringShouldMaskPassword() {
        UserAuthSnapshotDTO user = new UserAuthSnapshotDTO(1L, 2L, "T", "alice", "爱丽丝",
                "$2a$10$abcdefghijklmnopqrstuv", "ACTIVE");

        assertThat(user.toString())
                .contains("alice")
                .doesNotContain("$2a$10$")
                .contains("passwordHash=****");
        assertThat(user.active()).isTrue();
    }

    @Test
    @DisplayName("JSON 往返不丢字段：OffsetDateTime 带偏移、Empty List 保持空集合")
    void jsonRoundTripShouldPreservePayload() throws Exception {
        // 与 LxJacksonCustomizer 的配置保持一致：不做时区归一化，否则 +08:00 会被改成 Z
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);

        TenantInfoDTO tenant = tenant("ROW", "ACTIVE", NOW.plusDays(7));
        PermissionSnapshotDTO permission = new PermissionSnapshotDTO(5L, 6L, "T006",
                List.of("ROLE_ADMIN"), List.of("system:user:list"), 4L);

        TenantInfoDTO decodedTenant = mapper.readValue(mapper.writeValueAsString(tenant), TenantInfoDTO.class);
        assertThat(decodedTenant).isEqualTo(tenant);
        assertThat(decodedTenant.expireAt().toInstant()).isEqualTo(tenant.expireAt().toInstant());
        assertThat(mapper.readValue(mapper.writeValueAsString(permission), PermissionSnapshotDTO.class))
                .isEqualTo(permission);
    }

    private static TenantInfoDTO withTenantType(String tenantType) {
        return new TenantInfoDTO(7L, "T007", "七号租户", tenantType, "ROW", null, null,
                "ACTIVE", null, 0L);
    }

    private static TenantInfoDTO tenant(String isolationMode, String status, OffsetDateTime expireAt) {
        return new TenantInfoDTO(7L, "T007", "七号租户", "ENTERPRISE", isolationMode, null, null,
                status, expireAt, 0L);
    }
}
