package com.lucidx.common.notify;
/**
 * 只有能确认对端未接受的临时失败允许重试。结果不明时保留死信供运营核对。
 */
public enum DeliveryResult {
    ACCEPTED,
    RETRYABLE,
    REJECTED,
    UNKNOWN
}
