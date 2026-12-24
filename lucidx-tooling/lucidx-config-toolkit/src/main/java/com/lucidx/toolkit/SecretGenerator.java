package com.lucidx.toolkit;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 使用 SecureRandom 生成部署密钥；输出只能由调用方写入受控环境。
 */
final class SecretGenerator {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final int TOKEN_BYTES = 32;

	private SecretGenerator() {
	}

	static Map<String, String> generate() {
		Map<String, String> values = new LinkedHashMap<>();
		for (String name : ConfigCatalog.secretNames()) {
			values.put(name, generateSecret(name));
		}
		return values;
	}

	private static String generateSecret(String name) {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		if ("LUCIDX_APIKEY_MASTER_KEY".equals(name)) {
			return Base64.getEncoder().encodeToString(bytes);
		}
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
