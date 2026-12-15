package com.lucidx.common.core.util;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

/**
 * 前置条件校验：不依赖 jakarta.validation，可在非 Web 场景（生成器、批处理、SDK）直接使用。
 *
 * <p>宁可在这里抛 {@link ServiceException}，也不要把 {@code null} 往下传——
 * 空指针在租户隔离链路上排查成本极高。</p>
 */
public final class LxPreconditions {

    private LxPreconditions() {
    }

    public static void isTrue(boolean expression, ErrorCode errorCode, String message) {
        if (!expression) {
            throw new ServiceException(errorCode, message);
        }
    }

    public static <T> T requireNonNull(T value, ErrorCode errorCode, String message) {
        if (value == null) {
            throw new ServiceException(errorCode, message);
        }
        return value;
    }

    public static String requireNonBlank(String value, ErrorCode errorCode, String message) {
        if (value == null || value.isBlank()) {
            throw new ServiceException(errorCode, message);
        }
        return value;
    }
}
