package com.lucidx.ai.infrastructure.mcp;

import java.util.Set;

/** Server-side allowlist for tools. Prompt text never expands this set. */
public final class McpToolPermissionPolicy {
	private final Set<String> allowedTools;
	private final boolean allowWrite;

	public McpToolPermissionPolicy(Set<String> allowedTools, boolean allowWrite) {
		this.allowedTools = Set.copyOf(allowedTools == null ? Set.of() : allowedTools);
		this.allowWrite = allowWrite;
	}

	public void requireAllowed(String toolName, boolean writeOperation) {
		if (toolName == null || !this.allowedTools.contains(toolName)) {
			throw new SecurityException("工具未获授权");
		}
		if (writeOperation && !this.allowWrite) {
			throw new SecurityException("写工具未获审批");
		}
	}
}
