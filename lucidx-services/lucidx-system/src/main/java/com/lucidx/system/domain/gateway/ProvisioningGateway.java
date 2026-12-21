package com.lucidx.system.domain.gateway;
import java.util.Optional;
import java.util.UUID;

import com.lucidx.system.domain.model.entity.ProvisioningRecord;

public interface ProvisioningGateway {
    /**
     * 获得本次开通请求的事务锁，在同一事务内查找原开通结果。
     */
    Optional<ProvisioningRecord> lockRequest(UUID requestId);

    void lockPackage(long packageId);

    void complete(ProvisioningRecord record);
}
