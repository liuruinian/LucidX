package com.lucidx.common.io;
/**
 * 转换器只提供可对外展示的固定消息，原始值与异常原因不会写入行级报告。
 */
public final class InvalidRow extends Exception {
    private static final long serialVersionUID = 1L;

    public InvalidRow(String message) {
        super(message);
    }

    public InvalidRow(String message, Throwable cause) {
        super(message, cause);
    }
}
