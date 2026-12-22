package com.lucidx.bff.auth;

import java.io.FileNotFoundException;
import java.io.UncheckedIOException;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.RedisScript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BffSessionScriptTest {

	@Test
	void packagedScriptMatchesOriginalWithoutCheckingTheFileForEachCommand() {
		for (String operation : List.of("read", "write", "delete")) {
			String path = "redis/session-" + operation + ".lua";
			RedisScript<Long> original = RedisScript.of(new ClassPathResource(path), Long.class);
			ClassPathResource bundled = new ClassPathResource(path) {
				@Override
				public long lastModified() {
					throw new AssertionError("不应在响应式请求中检查文件时间");
				}
			};
			RedisScript<Long> script = BffSessionService.sessionScript(bundled, Long.class);

			assertThat(script.getScriptAsString()).isEqualTo(original.getScriptAsString());
			String expected = original.getSha1();
			for (int read = 0; read < 3; read++) {
				assertThat(script.getSha1()).isEqualTo(expected);
			}
		}
	}

	@Test
	void missingScriptFailsDuringInitializationWithTheOriginalCause() {
		assertThatThrownBy(() -> BffSessionService.sessionScript(
				new ClassPathResource("redis/missing-session-script.lua"), Long.class))
			.isInstanceOf(UncheckedIOException.class)
			.hasCauseInstanceOf(FileNotFoundException.class);
	}
}
