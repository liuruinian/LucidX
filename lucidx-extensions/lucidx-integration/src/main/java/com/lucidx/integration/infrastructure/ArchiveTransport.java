package com.lucidx.integration.infrastructure;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.lucidx.common.notify.Channel;
import com.lucidx.common.notify.DeliveryResult;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NotificationTransport;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;

public final class ArchiveTransport implements NotificationTransport {
    private final ObjectStore archive;

    public ArchiveTransport(ObjectStore archive) {
        this.archive = archive;
    }

    @Override
    public Channel channel() {
        return Channel.ARCHIVE;
    }

    @Override
    public DeliveryResult deliver(Notice notice) {
        if (notice.channel() != channel()) {
            throw new IllegalArgumentException("归档渠道不匹配");
        }
        // deliveryId 在授权事务中由服务端生成，重试只写同一份私有回执。
        String object = notice.deliveryId().toString().replace("-", "");
        var key = new ObjectKey(notice.tenantId() + "/" + object);
        byte[] bytes = (notice.subject() + "\n" + notice.body() + "\n").getBytes(StandardCharsets.UTF_8);
        try (var source = new ByteArrayInputStream(bytes)) {
            archive.put(key, "text/plain", bytes.length, source);
            return DeliveryResult.ACCEPTED;
        } catch (IOException failure) {
            return DeliveryResult.RETRYABLE;
        }
    }
}
