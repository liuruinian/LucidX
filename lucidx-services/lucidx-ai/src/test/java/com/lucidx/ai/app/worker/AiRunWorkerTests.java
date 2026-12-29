package com.lucidx.ai.app.worker;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiRunWorkerTests {
	@Test
	void relayWhenLimitIsZeroRejectsIt() {
		assertThatThrownBy(() -> new RunOutboxRelay(null, null).relay(0))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
