package com.lucidx.common.permission;

/**
 * JSON、导出及安全摘要共用的纯 Java 字段投影；不修改原始对象。
 */
public final class FieldMasker {
    private FieldMasker() {
    }

    public static Object protect(Object value, FieldAccess access, SensitiveField.Mask mask) {
        if (access == null || access.read() == FieldAccess.Read.HIDDEN || value == null) return null;
        if (access.read() == FieldAccess.Read.RAW) return value;
        if (!(value instanceof String text)) return "***";
        return mask(text, mask);
    }

    public static String mask(String value, SensitiveField.Mask mask) {
        if (value == null) return null;
        if (value.isEmpty()) return "";
        return switch (mask) {
            case EMAIL -> {
                int at = value.indexOf('@');
                if (at <= 0 || at == value.length() - 1) yield "***";
                // 不暴露域名；幂等，已脱敏内容不会恢复或越缩越短。
                yield value.substring(0, value.offsetByCodePoints(0, 1)) + "***@***";
            }
            case MOBILE -> {
                if (value.matches("[0-9]{3}\\*{4}[0-9]{4}")) yield value;
                String digits = value.replaceAll("[^0-9]", "");
                yield digits.length() >= 11 ? digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4) : "***";
            }
            case REDACT -> "***";
        };
    }
}
