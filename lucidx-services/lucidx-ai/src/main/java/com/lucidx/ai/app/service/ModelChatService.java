package com.lucidx.ai.app.service;

import java.util.List;
import java.util.UUID;

public interface ModelChatService {
	ChatCompletionView complete(Long tenantId, UUID modelId, List<ChatMessageRequest> messages);
}
