package com.lucidx.common.permission;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

class FieldPolicyTest {
    private final FieldDefinition email = new FieldDefinition("email", "user:field:email", SensitiveField.Mask.EMAIL, Set.of("user:read"));

    @Test
    void defaultHiddenAndRoleUnion() {
        var none = FieldPolicyResolver.resolve(1L, 2L, 3L, "user:read", List.of(email), List.of());
        assertThat(none.access(email.permissionPrefix())).isEqualTo(FieldAccess.hidden());
        var union = FieldPolicyResolver.resolve(1L, 2L, 3L, "user:read", List.of(email), List.of(
            Set.of(email.maskedPermission()), Set.of(email.rawPermission(), email.writePermission())));
        assertThat(union.access(email.permissionPrefix())).isEqualTo(new FieldAccess(FieldAccess.Read.RAW, true));
        assertThat(FieldPolicySnapshot.deny("user:read").access("unknown").privileged()).isFalse();
        assertThat(FieldPolicyResolver.resolve(1L, 2L, 3L, "user:write", List.of(email), List.of(Set.of(email.rawPermission()))).fields()).isEmpty();
    }

    @Test
    void invalidIdentityDefinitionsAndPoliciesNeverGrantRaw() {
        assertThatThrownBy(() -> new FieldPolicySnapshot(null, null, null, "user:read", Map.of("email", new FieldAccess(FieldAccess.Read.RAW, true)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldPolicySnapshot(0L, 0L, -1L, "user:read", Map.of("email", new FieldAccess(FieldAccess.Read.MASKED, false)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldPolicySnapshot(1L, 2L, 3L, "SQL OR 1=1", Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldAccess(null, false)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new FieldDefinition("bad;sql", "user:email", SensitiveField.Mask.EMAIL, Set.of("user:read"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldDefinition("email", "bad sql", SensitiveField.Mask.EMAIL, Set.of("user:read"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FieldDefinition("email", "user:email", SensitiveField.Mask.EMAIL, Set.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FieldPolicyResolver.resolve(1L, 2L, 3L, "user:read", List.of(email, email), List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void maskingIsSafeIdempotentAndDoesNotExposeMalformedValues() {
        var masked = new FieldAccess(FieldAccess.Read.MASKED, false);
        assertThat(FieldMasker.protect("private@example.org", masked, SensitiveField.Mask.EMAIL)).isEqualTo("p***@***");
        assertThat(FieldMasker.mask("p***@***", SensitiveField.Mask.EMAIL)).isEqualTo("p***@***");
        assertThat(FieldMasker.mask("bad", SensitiveField.Mask.EMAIL)).isEqualTo("***");
        assertThat(FieldMasker.mask("a@", SensitiveField.Mask.EMAIL)).isEqualTo("***");
        assertThat(FieldMasker.mask("13800001234", SensitiveField.Mask.MOBILE)).isEqualTo("138****1234");
        assertThat(FieldMasker.mask("138****1234", SensitiveField.Mask.MOBILE)).isEqualTo("138****1234");
        assertThat(FieldMasker.mask("123", SensitiveField.Mask.MOBILE)).isEqualTo("***");
        assertThat(FieldMasker.protect(12, masked, SensitiveField.Mask.REDACT)).isEqualTo("***");
        assertThat(FieldMasker.protect("raw", FieldAccess.hidden(), SensitiveField.Mask.REDACT)).isNull();
        assertThat(FieldMasker.protect("raw", new FieldAccess(FieldAccess.Read.RAW, false), SensitiveField.Mask.REDACT)).isEqualTo("raw");
        assertThat(FieldMasker.protect(null, masked, SensitiveField.Mask.EMAIL)).isNull();
        assertThat(FieldMasker.mask("", SensitiveField.Mask.REDACT)).isEmpty();
        assertThat(FieldMasker.mask(null, SensitiveField.Mask.REDACT)).isNull();
        assertThat(FieldMasker.mask("secret", SensitiveField.Mask.REDACT)).isEqualTo("***");
    }

    @Test
    void diagnosticMessagesAndStacksDoNotLeakProtectedValues() {
        assertThat(SensitiveLogSanitizer.sensitiveKey("password_hash")).isTrue();
        assertThat(SensitiveLogSanitizer.sensitiveKey("mobile")).isTrue();
        assertThat(SensitiveLogSanitizer.sensitiveKey("status")).isFalse();
        assertThat(SensitiveLogSanitizer.sensitiveKey(null)).isFalse();
        assertThat(SensitiveLogSanitizer.message("email=private@example.org mobile=13800001234")).doesNotContain("private", "13800001234");
        assertThat(SensitiveLogSanitizer.message("failed for private@example.org 13800001234")).doesNotContain("private", "13800001234");
        assertThat(SensitiveLogSanitizer.message(null)).isEmpty();
        assertThat(SensitiveLogSanitizer.message("x".repeat(2000))).contains("已省略");
        assertThat(SensitiveLogSanitizer.exceptionSummary(new IllegalArgumentException("secret raw"))).contains("IllegalArgumentException").doesNotContain("secret raw");
    }
}
