package com.lucidx.common.logging.property;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class MetricsPropertiesTest {

	@Test
	void constructorRejectsInvalidSettingsWithoutExposingCredentials() {
		String token = UUID.randomUUID().toString();
		assertThat(new MetricsProperties("127.0.0.1", 0, token).toString()).doesNotContain(token);
		assertThatIllegalArgumentException().isThrownBy(() -> new MetricsProperties("127.0.0.1", 65536, token))
			.withMessageNotContaining(token);
		assertThatIllegalArgumentException().isThrownBy(() -> new MetricsProperties("127.0.0.1", 9400, ""));
	}
}
