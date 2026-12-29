package com.lucidx.ai.infrastructure.security;

import java.net.URI;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboundUrlPolicyTests {
	@Test
	void requireHttpsPublicWhenUrlUsesHttpRejectsIt() {
		assertThatThrownBy(() -> OutboundUrlPolicy.requireHttpsPublic(URI.create("http://example.com")))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void requireHttpsPublicWhenUrlTargetsLoopbackRejectsIt() {
		assertThatThrownBy(() -> OutboundUrlPolicy.requireHttpsPublic(URI.create("https://127.0.0.1")))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
