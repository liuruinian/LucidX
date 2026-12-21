package com.lucidx.common.core.security;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InternalCredentialTest {

	@Test
	void matchesAcceptsOnlyOneUnmodifiedHeader() {
		String value = UUID.randomUUID().toString();

		assertThat(InternalCredential.matches(value, Collections.enumeration(List.of(value)))).isTrue();
		assertThat(InternalCredential.matches(value, Collections.enumeration(List.of(value, value)))).isFalse();
		assertThat(InternalCredential.matches(value, Collections.emptyEnumeration())).isFalse();
		assertThat(InternalCredential.matchesValue(value, value + "," + value)).isFalse();
		assertThat(InternalCredential.matchesValue(value, null)).isFalse();
		assertThat(InternalCredential.matchesValue(null, value)).isFalse();
		assertThat(InternalCredential.matchesValue("", "")).isFalse();
	}
}
