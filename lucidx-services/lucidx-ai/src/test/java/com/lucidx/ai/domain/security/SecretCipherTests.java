package com.lucidx.ai.domain.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTests {

	@Test
	void encryptWhenPlaintextIsRepeatedProducesDifferentAuthenticatedCiphertexts() {
		SecretCipher cipher = SecretCipher.fromBase64Key(
			"MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

		String first = cipher.encrypt("supplier-secret");
		String second = cipher.encrypt("supplier-secret");

		assertThat(first).startsWith("AI:v1:").isNotEqualTo(second);
		assertThat(cipher.decrypt(first)).isEqualTo("supplier-secret");
		assertThat(cipher.decrypt(second)).isEqualTo("supplier-secret");
	}

	@Test
	void decryptWhenCiphertextIsMalformedFailsWithoutReturningPlaintext() {
		SecretCipher cipher = SecretCipher.fromBase64Key(
			"MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

		assertThatThrownBy(() -> cipher.decrypt("AI:v1:not-base64"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("密文");
	}

	@Test
	void fromBase64KeyWhenKeyIsNotAes256FailsClosed() {
		assertThatThrownBy(() -> SecretCipher.fromBase64Key("c2hvcnQ="))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("32 字节");
	}
}
