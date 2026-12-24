package com.lucidx.system.app.service.support;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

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
	@DisplayName("版本化信封携带 key ID 且当前密钥可解密")
	void versionedEnvelopeShouldContainKeyIdAndRoundTrip() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("key-2026", KEY, Map.of(), true);

		String encrypted = cipher.encrypt("sk_versioned");

		assertThat(cipher.currentKeyId()).isEqualTo("key-2026");
		assertThat(encrypted).startsWith("AK:v2:key-2026:").doesNotContain("sk_versioned");
		assertThat(cipher.decrypt(encrypted)).isEqualTo("sk_versioned");
		assertThat(cipher.verify(encrypted)).isTrue();
		assertThat(cipher.requiresReencryption(encrypted)).isFalse();
	}

	@Test
	@DisplayName("旧 AK:v1 密文通过 previous key 解密并升级为当前版本")
	void legacyEnvelopeShouldDecryptThroughPreviousKey() {
		String legacy = new ApiKeySecretCipher(KEY).encrypt("sk_legacy");
		ApiKeySecretCipher rotated = new ApiKeySecretCipher("key-2026", OTHER_KEY, Map.of("v1", KEY), true);

		String upgraded = rotated.reencrypt(legacy);

		assertThat(rotated.decrypt(legacy)).isEqualTo("sk_legacy");
		assertThat(rotated.requiresReencryption(legacy)).isTrue();
		assertThat(upgraded).startsWith("AK:v2:key-2026:");
		assertThat(rotated.decrypt(upgraded)).isEqualTo("sk_legacy");
		assertThat(rotated.requiresReencryption(upgraded)).isFalse();
	}

	@Test
	@DisplayName("旧版本 v2 密文通过 previous key 解密并重加密")
	void previousVersionedEnvelopeShouldDecryptAndReencrypt() {
		ApiKeySecretCipher previous = new ApiKeySecretCipher("key-old", KEY, Map.of(), true);
		String oldCipher = previous.encrypt("sk_previous");
		ApiKeySecretCipher current = new ApiKeySecretCipher("key-new", OTHER_KEY, Map.of("key-old", KEY), true);

		String upgraded = current.reencrypt(oldCipher);

		assertThat(current.decrypt(oldCipher)).isEqualTo("sk_previous");
		assertThat(upgraded).startsWith("AK:v2:key-new:");
		assertThat(current.decrypt(upgraded)).isEqualTo("sk_previous");
	}

	@Test
	@DisplayName("未知 key ID 失败关闭且不泄露密钥材料")
	void unknownKeyIdShouldFailClosed() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("key-current", KEY, Map.of(), true);
		String unknown = "AK:v2:key-missing:bm90LWEtcmVhbC1wYXlsb2Fk";

		assertThatThrownBy(() -> cipher.decrypt(unknown))
			.isInstanceOf(ServiceException.class)
			.hasMessageNotContaining(KEY).hasMessageNotContaining(unknown);
		assertThat(cipher.verify(unknown)).isFalse();
	}

	@Test
	@DisplayName("关闭版本化写入时保持 AK:v1 兼容格式")
	void disabledVersionedWritesShouldPreserveLegacyFormat() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("v1", KEY, Map.of(), false);

		String encrypted = cipher.encrypt("sk_legacy_write");

		assertThat(encrypted).startsWith("AK:v1:");
		assertThat(new ApiKeySecretCipher(KEY).decrypt(encrypted)).isEqualTo("sk_legacy_write");
	}

	@Test
	@DisplayName("迁移窗口内旧格式写入仍使用已登记的 v1 密钥")
	void legacyWritesDuringMigrationShouldUseRegisteredV1Key() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("key-2026", OTHER_KEY, Map.of("v1", KEY), false);

		String encrypted = cipher.encrypt("sk_migration");

		assertThat(encrypted).startsWith("AK:v1:");
		assertThat(new ApiKeySecretCipher(KEY).decrypt(encrypted)).isEqualTo("sk_migration");
	}

	@Test
	@DisplayName("校验拒绝损坏密文，重加密保留明文")
	void verifyShouldRejectMalformedCiphertextAndReencryptShouldPreservePlaintext() {
		ApiKeySecretCipher cipher = new ApiKeySecretCipher("key-2026", KEY, Map.of(), true);
		String encrypted = cipher.encrypt("sk_verify");

		assertThat(cipher.verify("AK:v2:key-2026:not-base64")).isFalse();
		assertThatThrownBy(() -> cipher.reencrypt("AK:v2:key-2026:not-base64"))
			.isInstanceOf(ServiceException.class);
		assertThat(cipher.decrypt(cipher.reencrypt(encrypted))).isEqualTo("sk_verify");
	}

	@Test
	@DisplayName("非法密钥环配置失败关闭")
	void invalidKeyRingShouldFailClosed() {
		assertThat(new ApiKeySecretCipher("", KEY, Map.of(), true).configured()).isFalse();
		assertThat(new ApiKeySecretCipher("key-2026", "not-base64", Map.of(), true).configured()).isFalse();
		assertThat(new ApiKeySecretCipher("key-2026", KEY, Map.of("key-2026", OTHER_KEY), true)
			.configured()).isFalse();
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
