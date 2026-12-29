package com.lucidx.ai.app.service;

import java.util.List;
import java.util.UUID;

public interface PublicChatService {
	PublicVisitorResult registerVisitor(UUID agentUuid);

	PublicSendResult send(UUID agentUuid, String token, UUID sessionId, String content, String idempotencyKey);

	List<RunEventResult> resume(String token, UUID sessionId, String lastEventId, int limit);

	void stop(String token, UUID sessionId);
}
