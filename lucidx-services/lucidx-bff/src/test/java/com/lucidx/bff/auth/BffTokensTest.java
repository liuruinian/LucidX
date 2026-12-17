package com.lucidx.bff.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 令牌工具")
class BffTokensTest {

    @Test
    void shouldGenerateUniqueRandomTokens() {
        assertThat(BffTokens.randomToken()).hasSize(43).isNotEqualTo(BffTokens.randomToken());
    }

    @Test
    void shouldMatchRfc7636S256Vector() {
        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        assertThat(BffTokens.codeChallenge(verifier))
                .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    @Test
    void shouldCompareTokensInConstantTime() {
        assertThat(BffTokens.constantTimeEquals("abc", "abc")).isTrue();
        assertThat(BffTokens.constantTimeEquals("abc", "abd")).isFalse();
        assertThat(BffTokens.constantTimeEquals(null, "abc")).isFalse();
    }
}
