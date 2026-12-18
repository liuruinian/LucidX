package com.lucidx.auth.bff;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("ID Token 声明校验")
class OidcValidatedSubjectTest {

    private static final String CLIENT_ID = "lucidx-bff";
    private static final String NONCE = "nonce-1";
    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    private static Jwt.Builder base() {
        return Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .claim("nonce", NONCE)
            .issuedAt(NOW.minusSeconds(10))
            .expiresAt(NOW.plusSeconds(300))
            .subject("sub-1");
    }

    private static Jwt.Builder singleAudience() {
        return base().audience(List.of(CLIENT_ID));
    }

    private static void assertInvalid(Jwt jwt) {
        assertThatThrownBy(() -> OidcProviderClient.validatedSubject(jwt, CLIENT_ID, NONCE, NOW))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌无效");
    }

    @Test
    @DisplayName("单一 audience 且无 azp：校验通过并返回 subject")
    void shouldAcceptSingleAudience() {
        assertThat(OidcProviderClient.validatedSubject(singleAudience().build(), CLIENT_ID, NONCE, NOW))
            .isEqualTo("sub-1");
    }

    @Test
    @DisplayName("多 audience 必须由 azp 指向当前客户端")
    void multiAudienceRequiresMatchingAzp() {
        Jwt withAzp = singleAudience().audience(List.of(CLIENT_ID, "other-client"))
            .claim("azp", CLIENT_ID).build();
        assertThat(OidcProviderClient.validatedSubject(withAzp, CLIENT_ID, NONCE, NOW)).isEqualTo("sub-1");

        assertInvalid(singleAudience().audience(List.of(CLIENT_ID, "other-client")).build());
        assertInvalid(singleAudience().audience(List.of(CLIENT_ID, "other-client"))
            .claim("azp", "other-client").build());
        assertInvalid(singleAudience().claim("azp", "other-client").build());
        assertInvalid(base().audience(List.of("other-client")).claim("azp", CLIENT_ID).build());
        assertInvalid(base().build());
    }

    @Test
    @DisplayName("nonce 必须精确匹配且非空")
    void nonceMustMatch() {
        assertInvalid(singleAudience().claim("nonce", "other-nonce").build());
        assertInvalid(singleAudience().claim("nonce", "").build());
        assertInvalid(singleAudience().claim("nonce", null).build());
        Jwt valid = singleAudience().build();
        assertThatThrownBy(() -> OidcProviderClient.validatedSubject(valid, CLIENT_ID, " ", NOW))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OidcProviderClient.validatedSubject(valid, CLIENT_ID, null, NOW))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("iat 必须存在且不允许明显来自未来")
    void issuedAtMustBePresentAndNotFuture() {
        assertInvalid(singleAudience().issuedAt(null).build());
        assertInvalid(singleAudience().issuedAt(NOW.plusSeconds(61)).build());
        Jwt skewed = singleAudience().issuedAt(NOW.plusSeconds(60)).build();
        assertThat(OidcProviderClient.validatedSubject(skewed, CLIENT_ID, NONCE, NOW)).isEqualTo("sub-1");
    }

    @Test
    @DisplayName("exp 必须存在、未过期且晚于 iat")
    void expiresAtMustBeValid() {
        assertInvalid(singleAudience().expiresAt(null).build());
        assertInvalid(singleAudience().expiresAt(NOW).build());
        assertInvalid(singleAudience().expiresAt(NOW.minusSeconds(1)).build());
        // 过期时间恰好等于当前时刻仍视为过期
        assertInvalid(singleAudience().issuedAt(NOW.minusSeconds(60)).expiresAt(NOW).build());
    }

    @Test
    @DisplayName("sub 必须是 1..255 的非空字符串")
    void subjectMustBeBoundedText() {
        assertInvalid(singleAudience().claim("sub", null).build());
        assertInvalid(singleAudience().claim("sub", 12345).build());
        assertInvalid(singleAudience().claim("sub", "   ").build());
        assertInvalid(singleAudience().claim("sub", "s".repeat(256)).build());
        assertThat(OidcProviderClient.validatedSubject(
            singleAudience().claim("sub", "s".repeat(255)).build(), CLIENT_ID, NONCE, NOW))
            .hasSize(255);
    }
}
