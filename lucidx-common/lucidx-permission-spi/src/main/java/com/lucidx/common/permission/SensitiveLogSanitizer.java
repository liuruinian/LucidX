package com.lucidx.common.permission;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 日志、错误和异步诊断固定隐藏敏感内容，与操作者是否有原文权限无关。
 */
public final class SensitiveLogSanitizer {
    public static final String HIDDEN = "[已隐藏]";
    private static final Set<String> KEYS = Set.of("email", "mobile", "phone", "contactphone", "password",
        "passwordhash", "secret", "clientsecret", "access_token", "refresh_token", "accesstoken", "refreshtoken",
        "authorization", "cookie", "set-cookie", "internalapitoken", "csrftoken", "idempotencykey",
        "body", "subject", "filename", "objectkey", "sha256",
        "source", "inputs", "rows", "appkey", "contactemail");
    private static final Pattern EMAIL = Pattern.compile("[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9])(?:\\+?86)?1[3-9][0-9]{9}(?![0-9])");

    private SensitiveLogSanitizer() {
    }

    public static boolean sensitiveKey(String key) {
        if (key == null) return false;
        String normalized = key.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
        return KEYS.stream().anyMatch(value -> value.replace("_", "").replace("-", "").equals(normalized));
    }

    public static String message(String value) {
        if (value == null) return "";
        if (value.length() > 1024) return "诊断消息过长，内容已省略";
        String bounded = value;
        // 带敏感参数名的自由格式异常无法安全判断值边界，整段替换而非只遮部分字符。
        if (Pattern.compile("(?i)(email|mobile|password|secret|access.?token|refresh.?token|邮箱|手机号|密码|密钥)\\s*[:=]")
            .matcher(bounded).find()) return "敏感参数处理失败，具体内容已隐藏";
        return PHONE.matcher(EMAIL.matcher(bounded).replaceAll(HIDDEN)).replaceAll(HIDDEN);
    }

    public static String exceptionSummary(Throwable error) {
        StringBuilder result = new StringBuilder(error.getClass().getSimpleName());
        // 只保留异常类型和代码位置，不包含任何异常/原因消息或 DTO 的 toString。
        var frames = error.getStackTrace();
        for (int i = 0; i < Math.min(frames.length, 12); i++) result.append("\n  at ").append(frames[i]);
        return result.toString();
    }
}
