package com.lucidx.ai.domain.agent;

import java.util.Set;
import java.util.UUID;

/** Immutable configuration snapshot used by a published Agent run. */
public record AgentRevision(
	UUID agentId,
	Long tenantId,
	String name,
	String systemPrompt,
	Set<String> resourceIds,
	int revision,
	UUID publishedRevisionId
) {

	public AgentRevision {
		if (agentId == null || tenantId == null || name == null || systemPrompt == null || resourceIds == null
				|| publishedRevisionId == null) {
			throw new IllegalArgumentException("Agent 发布配置不能为空");
		}
		if (tenantId <= 0 || name.isBlank() || systemPrompt.isBlank() || revision <= 0) {
			throw new IllegalArgumentException("Agent 发布配置不合法");
		}
		if (resourceIds.stream().anyMatch(resource -> resource == null || resource.isBlank())) {
			throw new IllegalArgumentException("Agent 资源不能为空");
		}
		resourceIds = Set.copyOf(resourceIds);
	}

	public static AgentRevision publish(UUID agentId, Long tenantId, String name, String systemPrompt,
		Set<String> resourceIds, int revision) {
		return new AgentRevision(agentId, tenantId, name, systemPrompt, resourceIds, revision, UUID.randomUUID());
	}

	public boolean isPublished() {
		return true;
	}
}
