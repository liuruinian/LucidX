package com.lucidx.integration.domain;
import java.util.List;
import java.util.Optional;

import com.lucidx.common.notify.Channel;

public interface IntegrationGrants {
    Optional<Binding> available(long tenantId, long keyId);

    void issue(Grant grant, long actor);

    List<Grant> list();

    boolean revoke(long id);

    Optional<AuthorizedKey> resolve(String consumer);

    record Binding(
        long userId,
        long version,
        String email,
        String mobile
    ) {
        @Override
        public String toString() {
            return "Binding[userId=" + userId + ", version=" + version + "]";
        }
    }

    record Grant(
        long id,
        long keyId,
        long boundUserId,
        long version,
        String label,
        Channel channel,
        String deliveryId
    ) {
    }

    record AuthorizedKey(
        long tenantId,
        String tenantCode,
        long sessionVersion,
        long grantId,
        String label
    ) {
    }
}
