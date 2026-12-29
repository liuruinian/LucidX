package com.lucidx.ai.infrastructure.mcp;

import java.util.Set;

/** Process policy for the opt-in stdio worker. It never invokes a shell. */
public final class StdioSandboxPolicy {
	private final Set<String> allowedExecutables;

	public StdioSandboxPolicy(Set<String> allowedExecutables) {
		this.allowedExecutables = Set.copyOf(allowedExecutables == null ? Set.of() : allowedExecutables);
	}

	public void requireAllowed(String executable) {
		if (executable == null || executable.contains("/") || executable.contains("\\")
				|| !this.allowedExecutables.contains(executable)) {
			throw new SecurityException("stdio 可执行文件未获授权");
		}
	}

	public ProcessBuilder createProcess(String executable, java.util.List<String> arguments) {
		this.requireAllowed(executable);
		if (arguments == null || arguments.size() > 32 || arguments.stream().anyMatch(value -> value.length() > 2048)) {
			throw new IllegalArgumentException("stdio 参数超限");
		}
		java.util.ArrayList<String> command = new java.util.ArrayList<>();
		command.add(executable);
		command.addAll(arguments);
		return new ProcessBuilder(command).redirectErrorStream(true);
	}
}
