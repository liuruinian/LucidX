package com.lucidx.ai.domain.agent;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentRevisionTests {

	@Test
	void publishCreatesImmutableRevisionAndDoesNotShareResourceSet() {
		UUID agentId = UUID.randomUUID();
		AgentRevision revision = AgentRevision.publish(agentId, 7L, "Support", "Answer briefly",
			Set.of("kb-1", "mcp-1"), 3);

		assertThat(revision.agentId()).isEqualTo(agentId);
		assertThat(revision.tenantId()).isEqualTo(7L);
		assertThat(revision.revision()).isEqualTo(3);
		assertThat(revision.resourceIds()).containsExactlyInAnyOrder("kb-1", "mcp-1");
		assertThat(revision.isPublished()).isTrue();
	}

	@Test
	void publishWhenResourceIdIsBlankRejectsTheDraft() {
		assertThatThrownBy(() -> AgentRevision.publish(UUID.randomUUID(), 7L, "Support", "Answer",
			Set.of(" "), 1))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("资源");
	}
}
