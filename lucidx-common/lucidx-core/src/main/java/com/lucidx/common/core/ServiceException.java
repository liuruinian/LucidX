package com.lucidx.common.core;

import java.text.MessageFormat;

/**
 * 业务异常：可预期的失败（参数错误、租户停用、权限不足等），由 GlobalExceptionHandler 转成 {@link R}。
 *
 * <p>非预期异常一律包装为 {@link ErrorCode#SYSTEM_ERROR}，不允许把堆栈细节透出给调用方。</p>
 */
public class ServiceException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int code;

    public ServiceException(int code, String message) {
        super(message);
        this.code = code;
    }

    public ServiceException(int code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public ServiceException(ErrorCode errorCode) {
        this(errorCode.getCode(), errorCode.getMessage());
    }

    public ServiceException(ErrorCode errorCode, String message) {
        this(errorCode.getCode(), message);
    }

    public ServiceException(ErrorCode errorCode, String message, Throwable cause) {
        this(errorCode.getCode(), message, cause);
    }

    /**
     * 按错误码模板做占位符替换，例如 {@code ServiceException.of(ErrorCode.NOT_FOUND, "用户", id)}。
     */
    public static ServiceException of(ErrorCode errorCode, Object... args) {
        return new ServiceException(errorCode.getCode(), MessageFormat.format(errorCode.getMessage(), args));
    }

    public static ServiceException paramInvalid(String message) {
        return new ServiceException(ErrorCode.PARAM_INVALID, message);
    }

    public int getCode() {
        return code;
    }
}
