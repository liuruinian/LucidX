package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 会话模型")
class BffSessionTest {

    @Test
    void shouldExpireByIdleAndAbsoluteTimeout() {
        Instant now = Instant.now();
        BffSession session = baseSession(now);
        session.setLastSeenAt(now.minus(Duration.ofMinutes(31)));
        session.setAbsoluteExpiresAt(now.plus(Duration.ofHours(1)));
        assertThat(session.expired(now, Duration.ofMinutes(30))).isTrue();

        session.setLastSeenAt(now);
        session.setAbsoluteExpiresAt(now.minus(Duration.ofSeconds(1)));
        assertThat(session.expired(now, Duration.ofMinutes(30))).isTrue();
    }

    @Test
    void shouldDetectAccessTokenExpiringAndExposeSafeProfile() {
        Instant now = Instant.now();
        BffSession session = baseSession(now);
        session.setAccessExpiresAt(now.plus(Duration.ofSeconds(30)));
        assertThat(session.accessExpiring(now, Duration.ofSeconds(60))).isTrue();
        assertThat(session.profile().permissions()).containsExactly("*");
        assertThat(session.profile().userId()).isEqualTo("1001");
    }

    @Test
    void shouldRoundTripThroughRedisJsonWithoutLosingInstants() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        BffSession session = baseSession(Instant.now());
        String json = mapper.writeValueAsString(session);
        BffSession restored = mapper.readValue(json, BffSession.class);
        assertThat(restored.getAccessToken()).isEqualTo("access-token");
        assertThat(restored.getRefreshToken()).isEqualTo("refresh-token");
        assertThat(restored.getAccessExpiresAt()).isEqualTo(session.getAccessExpiresAt());
        assertThat(restored.toString()).doesNotContain("access-token").doesNotContain("refresh-token");
    }

    private BffSession baseSession(Instant now) {
        BffSession session = new BffSession();
        session.setSessionId("session-id");
        session.setUserId("1001");
        session.setUsername("admin");
        session.setTenantId("1");
        session.setTenantCode("platform");
        session.setIsolation("ROW");
        session.setPermissions(List.of("*"));
        session.setRoles(List.of("ROLE_ADMIN"));
        session.setSessionVersion(0);
        session.setAccessToken("access-token");
        session.setRefreshToken("refresh-token");
        session.setAccessExpiresAt(now.plus(Duration.ofHours(2)));
        session.setRefreshExpiresAt(now.plus(Duration.ofDays(7)));
        session.setCreatedAt(now);
        session.setLastSeenAt(now);
        session.setAbsoluteExpiresAt(now.plus(Duration.ofHours(12)));
        session.setCsrfToken("csrf-token");
        return session;
    }
}
