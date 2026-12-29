package com.lucidx.ai.adapter.publicapi;

import java.util.UUID;

import com.lucidx.ai.app.service.AgentQueryService;
import com.lucidx.ai.app.service.PublicAgentResult;
import com.lucidx.ai.config.AiProperties;
import com.lucidx.common.core.R;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/ai-public/agent")
public class PublicAgentController {
	private final AgentQueryService queryService;
	private final AiProperties properties;

	public PublicAgentController(AgentQueryService queryService, AiProperties properties) {
		this.queryService = queryService;
		this.properties = properties;
	}

	@GetMapping("/{uuid}")
	public R<PublicAgentResult> get(@PathVariable UUID uuid) {
		if (!this.properties.isPublicChatEnabled()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "公开 Agent 不存在");
		}
		return R.ok(this.queryService.findPublic(uuid)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "公开 Agent 不存在")));
	}
}
