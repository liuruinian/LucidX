package com.lucidx.common.core.config;
import java.net.URI;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

/**
 * Shared startup checks. Errors identify settings, never their values.
 */
public final class ProductionSettings {
    private static final Set<String> PROFILES = Set.of("prod", "production", "cloud");

    private ProductionSettings() {
    }

    public static boolean production(String... profiles) {
        return Arrays.stream(profiles).map(p -> p.toLowerCase(Locale.ROOT)).anyMatch(PROFILES::contains);
    }

    public static boolean production(String[] active, String[] defaults) {
        return production(active.length == 0 ? defaults : active);
    }

    public static void marker(String service, String group, String marker) {
        if (group == null || group.isBlank() || !(service + ".yaml@" + group).equals(marker)) {
            throw new IllegalStateException("Nacos 配置缺失或分组不匹配，检查 " + service + " 的 lucidx.smoke.marker");
        }
    }

    public static void secret(String setting, String value) {
        String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT);
        if (normalized.length() < 32 || normalized.chars().distinct().limit(6).count() < 6
            || normalized.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))
            || normalized.contains("${") || normalized.startsWith("{noop}")
            || normalized.contains("dev-secret") || normalized.contains("changeme")
            || normalized.contains("change-me") || normalized.contains("replace-me")
            || normalized.contains("<replace") || normalized.contains("example-secret")) {
            throw new IllegalStateException("生产环境必须提供独立的非默认密钥，至少 32 字符。检查 " + setting);
        }
    }

    public static void masterKey(String value) {
        secret("LUCIDX_APIKEY_MASTER_KEY", value);
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("LUCIDX_APIKEY_MASTER_KEY 必须是 Base64 编码");
        }
        try {
            if (decoded.length != 32) {
                throw new IllegalStateException("LUCIDX_APIKEY_MASTER_KEY 解码后必须是 32 字节");
            }
        } finally {
            Arrays.fill(decoded, (byte) 0);
        }
    }

    public static URI https(String setting, String value) {
        if (value != null) {
            try {
                URI uri = URI.create(value);
                if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getRawFragment() == null
                    && uri.getPort() != 0 && uri.getPort() <= 65535) {
                    return uri;
                }
            } catch (IllegalArgumentException invalid) {
                // URI parse errors may include credentials or secrets from a malformed URL.
            }
        }
        throw new IllegalStateException(setting + " 必须配置为 HTTPS 绝对地址且不含凭据或片段");
    }
}
