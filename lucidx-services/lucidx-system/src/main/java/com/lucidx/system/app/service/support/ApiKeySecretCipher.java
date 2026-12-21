package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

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
 * <p>主密钥来自环境变量；缺失或长度不对时拒绝写操作而不是回退明文。
 * 存储格式 {@code AK:v1:Base64(iv(12) + ciphertext + tag(16))}。</p>
 */
@Component
public class ApiKeySecretCipher {

	private static final String PREFIX = "AK:v1:";
	private static final String ALGORITHM = "AES/GCM/NoPadding";
	private static final int IV_LENGTH = 12;
	private static final int TAG_BITS = 128;
	private static final int KEY_BYTES = 32;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final byte @Nullable [] masterKey;
	private final @Nullable String configError;

	@Autowired
	public ApiKeySecretCipher(ApiKeyProperties settings) {
		this(settings.getMasterKey());
	}

	public ApiKeySecretCipher(@Nullable String masterKeyBase64) {
		byte[] decoded = null;
		String error = null;
		if (masterKeyBase64 == null || masterKeyBase64.isBlank()) {
			error = "未配置 LUCIDX_APIKEY_MASTER_KEY，API-Key Secret 加解密不可用";
		}
		else {
			try {
				decoded = Base64.getDecoder().decode(masterKeyBase64.trim());
				if (decoded.length != KEY_BYTES) {
					error = "LUCIDX_APIKEY_MASTER_KEY 必须是 Base64 编码的 32 字节密钥";
					decoded = null;
				}
			}
			catch (IllegalArgumentException failure) {
				error = "LUCIDX_APIKEY_MASTER_KEY 不是合法 Base64";
			}
		}
		this.masterKey = decoded;
		this.configError = error;
	}

	public boolean configured() {
		return this.masterKey != null;
	}

	public String encrypt(String plaintext) {
		byte[] key = requireKey();
		if (plaintext == null || plaintext.isBlank()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "Secret 不能为空");
		}
		try {
			byte[] iv = new byte[IV_LENGTH];
			RANDOM.nextBytes(iv);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
			byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			byte[] payload = new byte[iv.length + encrypted.length];
			System.arraycopy(iv, 0, payload, 0, iv.length);
			System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
			return PREFIX + Base64.getEncoder().encodeToString(payload);
		}
		catch (Exception failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 加密失败", failure);
		}
	}

	public String decrypt(String ciphertext) {
		byte[] key = requireKey();
		if (ciphertext == null || !ciphertext.startsWith(PREFIX)) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 密文格式非法");
		}
		try {
			byte[] payload = Base64.getDecoder().decode(ciphertext.substring(PREFIX.length()));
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
		catch (Exception failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Secret 解密失败，请检查主密钥是否正确", failure);
		}
	}

	private byte[] requireKey() {
		if (this.masterKey == null) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, this.configError);
		}
		return this.masterKey;
	}
}
