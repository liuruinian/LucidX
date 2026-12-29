package com.lucidx.ai.app.service;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.config.AiProperties;
import com.lucidx.ai.app.service.impl.PublicChatServiceImpl;
import com.lucidx.ai.infrastructure.security.VisitorTokenService;
import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class PublicChatAuthorizationIntegrationTest {
	@Test
	void sendWhenIdempotencyKeyRepeatsReturnsSameRunAndStopAbortsSession() {
		var container = LxPostgresContainer.get();
		String schema = "public_chat_test";
		PGSimpleDataSource dataSource = new PGSimpleDataSource();
		dataSource.setURL(container.getJdbcUrl());
		dataSource.setUser(container.getUsername());
		dataSource.setPassword(container.getPassword());
		dataSource.setCurrentSchema(schema);
		JdbcTemplate jdbc = new JdbcTemplate(dataSource);
		jdbc.execute("CREATE SCHEMA IF NOT EXISTS " + schema);
		Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
			.locations("classpath:db/extensions/ai").table("flyway_history_ai").load().migrate();
		UUID agent = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO lx_ai_agent (id, tenant_id, name, slug, draft_revision, published_revision, public_uuid)
			VALUES (?, 9, 'Public', 'public', 1, 1, ?)
			""", agent, agent);
		jdbc.update("""
			INSERT INTO lx_ai_agent_revision (id, tenant_id, agent_id, revision, system_prompt, published_at)
			VALUES (?, 9, ?, 1, 'system', CURRENT_TIMESTAMP)
			""", UUID.randomUUID(), agent);
		AiProperties properties = new AiProperties();
		properties.setPublicTokenSecret("public-test-secret");
		VisitorTokenService tokenService = new VisitorTokenService(properties);
		PublicChatService service = new PublicChatServiceImpl(jdbc, tokenService,
			(runId, lastEventId, limit) -> List.of());

		PublicVisitorResult visitor = service.registerVisitor(agent);
		PublicSendResult first = service.send(agent, visitor.token(), null, "hello", "idempotent-1");
		PublicSendResult duplicate = service.send(agent, visitor.token(), first.sessionId(), "hello", "idempotent-1");

		assertThat(duplicate.duplicate()).isTrue();
		assertThat(duplicate.runId()).isEqualTo(first.runId());
		service.stop(visitor.token(), first.sessionId());
		assertThat(jdbc.queryForObject("SELECT status FROM lx_ai_session WHERE id = ?", String.class,
			first.sessionId())).isEqualTo("ABORTED");
	}
}
