package com.lucidx.system.domain.model.entity;
import java.util.UUID;

public record ProvisioningRecord(
    UUID requestId,
    long operatorId,
    String requestProof,
    ProvisionedTenant result
) {
    @Override
    public String toString() {
        return "ProvisioningRecord[requestId=" + requestId + "]";
    }
}
