package com.lucidx.ai.infrastructure.mcp;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McpSecurityPolicyTests {
	@Test
	void schemaValidatorWhenRequiredParameterIsMissingRejectsCall() {
		assertThatThrownBy(() -> McpToolSchemaValidator.validate(Map.of("type", "object",
			"required", List.of("query"), "properties", Map.of("query", Map.of("type", "string"))), Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void permissionPolicyWhenToolIsNotAllowlistedRejectsCall() {
		assertThatThrownBy(() -> new McpToolPermissionPolicy(Set.of("read"), false).requireAllowed("write", true))
			.isInstanceOf(SecurityException.class);
	}

	@Test
	void stdioPolicyWhenExecutableContainsPathRejectsEscapeAttempt() {
		assertThatThrownBy(() -> new StdioSandboxPolicy(Set.of("node")).createProcess("../node", List.of()))
			.isInstanceOf(SecurityException.class);
	}
}
