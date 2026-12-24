package com.lucidx.system.domain.model.value;

/** 尚未回退的 API-Key 密文修订。 */
public record ApiKeySecretRevision(long id, long bindId, long tenantId, String oldCipher, String newCipher) {
}
