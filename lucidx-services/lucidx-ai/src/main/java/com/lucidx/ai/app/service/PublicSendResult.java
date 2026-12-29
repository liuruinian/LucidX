package com.lucidx.ai.app.service;

import java.util.UUID;

public record PublicSendResult(UUID sessionId, UUID runId, UUID userMessageId, UUID assistantMessageId,
		boolean duplicate) { }
