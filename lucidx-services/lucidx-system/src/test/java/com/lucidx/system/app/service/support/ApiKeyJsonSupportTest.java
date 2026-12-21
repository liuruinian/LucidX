package com.lucidx.system.app.service.support;

import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiKeyJsonSupportTest {

	private final ApiKeyJsonSupport json = new ApiKeyJsonSupport(JsonMapper.builder().build());

	@Test
	void readHostsAndNodesReturnEmptyCollectionsForJsonNull() {
		assertThat(this.json.readHosts("null")).isEmpty();
		assertThat(this.json.readNodes("null")).isEmpty();
		assertThat(this.json.readHosts(null)).isEmpty();
	}

	@Test
	void validateExtJsonChecksSizeBeforeParsingAndKeepsFailurePrivate() {
		this.json.validateExtJson("{\"value\":1}");
		assertThatThrownBy(() -> this.json.validateExtJson("x".repeat(8193)))
			.isInstanceOf(ServiceException.class).hasMessageContaining("8192");
		assertThatThrownBy(() -> this.json.validateExtJson("{private-marker"))
			.isInstanceOf(ServiceException.class).hasCauseInstanceOf(JacksonException.class)
			.hasMessageNotContaining("private-marker");
	}
}
