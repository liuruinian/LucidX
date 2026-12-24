package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.config.ApiKeyProperties;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * API-Key Secret 的 AES-256-GCM 加解密。
 *
 * <p>新格式为 {@code AK:v2:<keyId>:Base64(iv(12) + ciphertext + tag(16))}；
 * 旧格式 {@code AK:v1:...} 在迁移窗口内通过密钥环中的 {@code v1} 解密。</p>
 */
@Component
public class ApiKeySecretCipher {

	private static final String LEGACY_PREFIX = "AK:v1:";

	private static final String VERSIONED_PREFIX = "AK:v2:";

	private static final String LEGACY_KEY_ID = "v1";

	private static final String ALGORITHM = "AES/GCM/NoPadding";

	private static final int IV_LENGTH = 12;

	private static final int TAG_BITS = 128;

	private static final int KEY_BYTES = 32;

	private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,31}");

	private static final SecureRandom RANDOM = new SecureRandom();

	private final String currentKeyId;

	private final Map<String, byte[]> keys;

	private final boolean versionedEnvelopeEnabled;

	private final @Nullable String configError;

	@Autowired
	public ApiKeySecretCipher(ApiKeyProperties settings) {
		this(settings.getCurrentKeyId(), settings.getMasterKey(), settings.getPreviousKeys(),
			settings.isVersionedEnvelopeEnabled());
	}

	public ApiKeySecretCipher(@Nullable String masterKeyBase64) {
		this(LEGACY_KEY_ID, masterKeyBase64, Map.of(), false);
	}

	public ApiKeySecretCipher(String currentKeyId, @Nullable String masterKeyBase64,
			Map<String, String> previousKeyBase64, boolean versionedEnvelopeEnabled) {
		String normalizedKeyId = currentKeyId == null ? "" : currentKeyId.trim();
		Map<String, byte[]> decoded = new LinkedHashMap<>();
		String error = null;
		if (!KEY_ID_PATTERN.matcher(normalizedKeyId).matches()) {
			error = "LUCIDX_APIKEY_CURRENT_KEY_ID 必须是 1~32 位字母、数字或 . _ -";
		}

		byte[] currentKey = decodeKey(masterKeyBase64);
		if (currentKey.length == 0) {
			error = missingKey(masterKeyBase64) ? "未配置 LUCIDX_APIKEY_MASTER_KEY，API-Key Secret 加解密不可用"
				: "LUCIDX_APIKEY_MASTER_KEY 必须是 Base64 编码的 32 字节密钥";
		}
		else if (error == null) {
			decoded.put(normalizedKeyId, currentKey);
		}

		if (previousKeyBase64 != null) {
			for (Map.Entry<String, String> entry : previousKeyBase64.entrySet()) {
				String keyId = entry.getKey() == null ? "" : entry.getKey().trim();
				byte[] previousKey = decodeKey(entry.getValue());
				if (!KEY_ID_PATTERN.matcher(keyId).matches() || decoded.containsKey(keyId)
						|| previousKey.length == 0) {
					if (error == null) {
						error = "LUCIDX_APIKEY_PREVIOUS_KEYS 配置无效";
					}
					continue;
				}
				decoded.put(keyId, previousKey);
			}
		}

		this.currentKeyId = normalizedKeyId;
		this.keys = Map.copyOf(decoded);
		this.versionedEnvelopeEnabled = versionedEnvelopeEnabled;
		this.configError = error;
	}

	public boolean configured() {
		return this.configError == null && this.keys.containsKey(this.currentKeyId);
	}

	public String currentKeyId() {
		return this.currentKeyId;
	}

	public String encrypt(String plaintext) {
		requireConfigured();
		requirePlaintext(plaintext);
		if (this.versionedEnvelopeEnabled) {
			return encryptVersioned(plaintext);
		}
		return encryptPayload(plaintext, requireKey(LEGACY_KEY_ID), LEGACY_PREFIX);
	}

	public String decrypt(String ciphertext) {
		requireConfigured();
		if (ciphertext == null) {
			throw invalidFormat();
		}
		if (ciphertext.startsWith(LEGACY_PREFIX)) {
			return decryptPayload(ciphertext.substring(LEGACY_PREFIX.length()), requireKey(LEGACY_KEY_ID));
		}
		if (ciphertext.startsWith(VERSIONED_PREFIX)) {
			String keyId = versionedKeyId(ciphertext);
			return decryptPayload(ciphertext.substring(ciphertext.indexOf(':', VERSIONED_PREFIX.length()) + 1),
				requireKey(keyId));
		}
		throw invalidFormat();
	}

	public String reencrypt(String ciphertext) {
		return encryptVersioned(decrypt(ciphertext));
	}

	public String downgrade(String ciphertext) {
		return encryptPayload(decrypt(ciphertext), requireKey(LEGACY_KEY_ID), LEGACY_PREFIX);
	}

	public boolean requiresDowngrade(String ciphertext) {
		return ciphertext != null && ciphertext.startsWith(VERSIONED_PREFIX);
	}

	public boolean verify(String ciphertext) {
		try {
			decrypt(ciphertext);
			return true;
		}
		catch (ServiceException invalid) {
			return false;
		}
	}

	public boolean requiresReencryption(String ciphertext) {
		if (ciphertext == null || !ciphertext.startsWith(VERSIONED_PREFIX)) {
			return true;
		}
		int separator = ciphertext.indexOf(':', VERSIONED_PREFIX.length());
		return separator < 0 || !this.currentKeyId
			.equals(ciphertext.substring(VERSIONED_PREFIX.length(), separator));
	}

	private String encryptVersioned(String plaintext) {
		return encryptPayload(plaintext, requireKey(this.currentKeyId),
			VERSIONED_PREFIX + this.currentKeyId + ":");
	}

	private String encryptPayload(String plaintext, byte[] key, String prefix) {
		try {
			byte[] iv = new byte[IV_LENGTH];
			RANDOM.nextBytes(iv);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
			byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			byte[] payload = new byte[iv.length + encrypted.length];
			System.arraycopy(iv, 0, payload, 0, iv.length);
			System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
			return prefix + Base64.getEncoder().encodeToString(payload);
		}
		catch (GeneralSecurityException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 加密失败", failure);
		}
	}

	private String decryptPayload(String encoded, byte[] key) {
		try {
			byte[] payload = Base64.getDecoder().decode(encoded);
			if (payload.length <= IV_LENGTH) {
				throw new IllegalArgumentException("payload too short");
			}
			byte[] iv = new byte[IV_LENGTH];
			System.arraycopy(payload, 0, iv, 0, IV_LENGTH);
			byte[] encrypted = new byte[payload.length - IV_LENGTH];
			System.arraycopy(payload, IV_LENGTH, encrypted, 0, encrypted.length);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
			return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException | IllegalArgumentException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 解密失败，请检查主密钥是否正确", failure);
		}
	}

	private void requireConfigured() {
		if (!configured()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, this.configError);
		}
	}

	private byte[] requireKey(String keyId) {
		byte[] key = this.keys.get(keyId);
		if (key == null) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 密文引用的主密钥未配置");
		}
		return key;
	}

	private static String versionedKeyId(String ciphertext) {
		int separator = ciphertext.indexOf(':', VERSIONED_PREFIX.length());
		if (separator < 0) {
			throw invalidFormat();
		}
		String keyId = ciphertext.substring(VERSIONED_PREFIX.length(), separator);
		if (!KEY_ID_PATTERN.matcher(keyId).matches()) {
			throw invalidFormat();
		}
		return keyId;
	}

	private static void requirePlaintext(@Nullable String plaintext) {
		if (plaintext == null || plaintext.isBlank()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "Secret 不能为空");
		}
	}

	private static byte[] decodeKey(@Nullable String encoded) {
		if (missingKey(encoded)) {
			return new byte[0];
		}
		try {
			byte[] decoded = Base64.getDecoder().decode(encoded.trim());
			return decoded.length == KEY_BYTES ? decoded : new byte[0];
		}
		catch (IllegalArgumentException invalid) {
			return new byte[0];
		}
	}

	private static boolean missingKey(@Nullable String encoded) {
		return encoded == null || encoded.isBlank();
	}

	private static ServiceException invalidFormat() {
		return new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 密文格式非法");
	}
}
