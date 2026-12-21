package com.lucidx.common.notify;
/**
 * 外部投递渠道。实现不得自行重试不确定的发送，也不得记录地址或正文。
 */
public interface NotificationTransport {
    Channel channel();

    DeliveryResult deliver(Notice notice);
}
