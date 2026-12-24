package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Optional;

import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySecretRevision;

/** API-Key 密文修订历史端口。 */
public interface ApiKeySecretRevisionGateway {

	List<ApiKeyBindRef> activeReferences(long tenantId, long afterId);

	Optional<ApiKeySecretRevision> latestActive(long bindId);

	void insert(long bindId, long tenantId, String oldCipher, String newCipher, String actor);

	void markActiveRolledBack(long bindId, String actor);

	boolean markRolledBack(long revisionId, long bindId, String actor);
}
