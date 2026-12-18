package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.util.Locale;

/**
 * 组织目录的纯领域字段校验，不依赖 Web 或持久化框架。
 */
final class OrganizationRules {
    private OrganizationRules() {
    }

    static Long id(Long value) {
        if (value == null || value <= 0) fail("主键必须为正数");
        return value;
    }

    static String code(String value) {
        String result = value == null ? "" : value.trim();
        if (!result.matches("^[A-Za-z][A-Za-z0-9_-]{1,63}$")) {
            fail("编码须以字母开头，仅含字母、数字、下划线或中划线，长度 2~64");
        }
        return result;
    }

    static String name(String value) {
        String result = value == null ? "" : value.trim();
        if (result.isEmpty() || result.length() > 128) fail("名称不能为空且不超过 128 字符");
        return result;
    }

    static Integer sort(Integer value) {
        int result = value == null ? 0 : value;
        if (result < 0) fail("排序值不能为负数");
        return result;
    }

    static String status(String value) {
        String result = value == null ? "ACTIVE" : value.trim().toUpperCase(Locale.ROOT);
        if (!result.equals("ACTIVE") && !result.equals("DISABLED")) fail("状态只能为 ACTIVE 或 DISABLED");
        return result;
    }

    static void fail(String message) {
        throw new ServiceException(ErrorCode.PARAM_INVALID, message);
    }
}
