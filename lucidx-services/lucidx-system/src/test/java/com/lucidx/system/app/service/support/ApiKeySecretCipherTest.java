package com.lucidx.system.app.service.support;

import java.security.SecureRandom;
import java.util.Base64;

import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("API-Key Secret AES-GCM 加解密")
class ApiKeySecretCipherTest {

	private static final String KEY = temporaryKey();
	private static final String OTHER_KEY = temporaryKey();

	@Test
	@DisplayName("加密后带 AK:v1: 前缀且可解密还原")
	void shouldEncryptAndDecrypt() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher(KEY);
		String plaintext = "sk_demo-secret-value";

		String encrypted = cipher.encrypt(plaintext);

		assertThat(encrypted).startsWith("AK:v1:").doesNotContain(plaintext);
		assertThat(cipher.decrypt(encrypted)).isEqualTo(plaintext);
	}

	@Test
	@DisplayName("相同明文两次加密密文不同（随机 IV）")
	void shouldUseRandomIv() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher(KEY);

		String first = cipher.encrypt("sk_same");
		String second = cipher.encrypt("sk_same");

		assertThat(first).isNotEqualTo(second);
	}

	@Test
	@DisplayName("错误主密钥解密失败")
	void wrongKeyShouldFail() {
		String encrypted = new ApiKeySecretCipher(KEY).encrypt("sk_demo");
		ApiKeySecretCipher other = new ApiKeySecretCipher(OTHER_KEY);

		assertThatThrownBy(() -> other.decrypt(encrypted))
			.isInstanceOf(ServiceException.class)
			.hasCauseInstanceOf(java.security.GeneralSecurityException.class)
			.hasMessageNotContaining(encrypted).hasMessageNotContaining(KEY).hasMessageNotContaining(OTHER_KEY);
	}

	@Test
	@DisplayName("未配置主密钥时失败关闭，不回退明文")
	void missingMasterKeyShouldFailClosed() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("");

		assertThat(cipher.configured()).isFalse();
		assertThatThrownBy(() -> cipher.encrypt("sk_demo"))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("LUCIDX_APIKEY_MASTER_KEY");
	}

	@Test
	@DisplayName("AppKey/Secret 生成符合约束")
	void generatorShouldProduceValidValues() {
		String appKey = ApiKeyGenerator.generateAppKey();
		String secret = ApiKeyGenerator.generateSecret();

		assertThat(appKey).matches("^[A-Za-z0-9._:@-]{1,128}$").startsWith("ak_");
		assertThat(secret).startsWith("sk_").hasSizeGreaterThan(30);
	}

	private static String temporaryKey() {
		byte[] material = new byte[32];
		new SecureRandom().nextBytes(material);
		return Base64.getEncoder().encodeToString(material);
	}
}
