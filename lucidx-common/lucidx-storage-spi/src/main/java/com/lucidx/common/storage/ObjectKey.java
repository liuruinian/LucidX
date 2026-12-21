package com.lucidx.common.storage;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 对象键只接受服务端生成的租户分区和随机文件名。原文件名始终只作展示用。
 */
public record ObjectKey(String value) {
    private static final Pattern FORMAT = Pattern.compile("[1-9][0-9]{0,18}/[0-9a-f]{32}");

    public ObjectKey {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("对象键无效");
        }
        parseTenant(value);
    }

    public static ObjectKey generate(long tenantId) {
        return new ObjectKey(tenantId + "/" + UUID.randomUUID().toString().replace("-", ""));
    }

    public long tenantId() {
        return parseTenant(value);
    }

    private static long parseTenant(String value) {
        return Long.parseLong(value, 0, value.indexOf('/'), 10);
    }
}
