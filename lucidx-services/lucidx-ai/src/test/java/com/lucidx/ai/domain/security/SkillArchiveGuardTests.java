package com.lucidx.ai.domain.security;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SkillArchiveGuardTests {
	@Test
	void safePathWhenEntryIsNestedStaysInsideWorkspace() {
		assertThat(SkillArchiveGuard.safePath(Path.of("/tenant/agent"), "scripts/run.sh"))
			.isEqualTo(Path.of("/tenant/agent/scripts/run.sh"));
	}

	@Test
	void safePathWhenEntryTraversesParentRejectsZipSlip() {
		assertThatThrownBy(() -> SkillArchiveGuard.safePath(Path.of("/tenant/agent"), "../secret.txt"))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
