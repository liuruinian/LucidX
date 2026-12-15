package com.lucidx.system.app.service.support;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * API-Key AppKey/Secret 随机生成器。
 */
public final class ApiKeyGenerator {

    private static final char[] ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private ApiKeyGenerator() {
    }

    public static String generateAppKey() {
        StringBuilder builder = new StringBuilder("ak_");
        for (int i = 0; i < 24; i++) {
            builder.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return builder.toString();
    }

    public static String generateSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "sk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
