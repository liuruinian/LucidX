package com.lucidx.ai.domain.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Encrypt secrets with AES-256-GCM and a fresh nonce for every value. */
public final class SecretCipher {
	private static final String PREFIX = "AI:v1:";
	private static final int KEY_BYTES = 32;
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final byte[] key;

	private final SecureRandom random;

	private SecretCipher(byte[] key) {
		this.key = key.clone();
		this.random = new SecureRandom();
	}

	public static SecretCipher fromBase64Key(String encodedKey) {
		if (encodedKey == null || encodedKey.isBlank()) {
			throw new IllegalArgumentException("AI 密钥缺失");
		}
		try {
			byte[] decoded = Base64.getDecoder().decode(encodedKey);
			if (decoded.length != KEY_BYTES) {
				throw new IllegalArgumentException("AI 密钥必须是 32 字节");
			}
			return new SecretCipher(decoded);
		}
		catch (IllegalArgumentException failure) {
			if (failure.getMessage() != null && failure.getMessage().contains("32 字节")) {
				throw failure;
			}
			throw new IllegalArgumentException("AI 密钥不是有效 Base64", failure);
		}
	}

	public String encrypt(String plaintext) {
		if (plaintext == null) {
			throw new IllegalArgumentException("明文密钥不能为空");
		}
		byte[] iv = new byte[IV_BYTES];
		this.random.nextBytes(iv);
		try {
			Cipher cipher = cipher(Cipher.ENCRYPT_MODE, iv);
			byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			ByteBuffer payload = ByteBuffer.allocate(iv.length + encrypted.length);
			payload.put(iv).put(encrypted);
			return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.array());
		}
		catch (GeneralSecurityException failure) {
			throw new IllegalStateException("AI 密钥加密失败", failure);
		}
	}

	public String decrypt(String ciphertext) {
		if (ciphertext == null || !ciphertext.startsWith(PREFIX)) {
			throw new IllegalArgumentException("AI 密文格式不正确");
		}
		try {
			byte[] payload = Base64.getUrlDecoder().decode(ciphertext.substring(PREFIX.length()));
			if (payload.length <= IV_BYTES) {
				throw new IllegalArgumentException("AI 密文格式不正确");
			}
			byte[] iv = new byte[IV_BYTES];
			byte[] encrypted = new byte[payload.length - IV_BYTES];
			System.arraycopy(payload, 0, iv, 0, IV_BYTES);
			System.arraycopy(payload, IV_BYTES, encrypted, 0, encrypted.length);
			return new String(cipher(Cipher.DECRYPT_MODE, iv).doFinal(encrypted), StandardCharsets.UTF_8);
		}
		catch (IllegalArgumentException failure) {
			throw new IllegalArgumentException("AI 密文格式不正确", failure);
		}
		catch (GeneralSecurityException failure) {
			throw new IllegalArgumentException("AI 密文校验失败", failure);
		}
	}

	private Cipher cipher(int mode, byte[] iv) throws GeneralSecurityException {
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(mode, new SecretKeySpec(this.key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
		return cipher;
	}
}
