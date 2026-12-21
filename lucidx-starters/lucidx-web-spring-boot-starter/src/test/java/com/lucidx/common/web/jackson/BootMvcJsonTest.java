package com.lucidx.common.web.jackson;

import com.lucidx.common.core.R;
import com.lucidx.common.permission.SensitiveField;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Use Boot's real MVC converters, with no manually installed test mapper. */
@SpringBootTest(classes = BootMvcJsonTest.TestWeb.class)
class BootMvcJsonTest {

	@Configuration(proxyBeanMethods = false)
	@EnableAutoConfiguration
	@Import(SampleController.class)
	static class TestWeb {
	}

	record Sample(long id, Long total, @SensitiveField(value = "email",
			mask = SensitiveField.Mask.EMAIL) String email) {
	}

	@RestController
	static class SampleController {
		@GetMapping("/sample")
		R<Sample> getSample() {
			return R.ok(new Sample(9007199254740993L, 52L, "private@example.org"));
		}
	}

	@Test
	void bootMvcKeepsIdsAndTotalsExact(@Autowired WebApplicationContext context) throws Exception {
		MockMvcBuilders.webAppContextSetup(context).build().perform(get("/sample"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.code").isNumber())
			.andExpect(jsonPath("$.data.id").isString()).andExpect(jsonPath("$.data.id").value("9007199254740993"))
			.andExpect(jsonPath("$.data.total").isString()).andExpect(jsonPath("$.data.total").value("52"));
	}

	@Test
	void bootMvcHidesSensitiveFieldsWithoutPolicy(@Autowired WebApplicationContext context) throws Exception {
		MockMvcBuilders.webAppContextSetup(context).build().perform(get("/sample"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.email").doesNotHaveJsonPath());
	}

	@Test
	void defaultMapperAlsoHidesFieldsWithoutPolicy(@Autowired JsonMapper mapper) {
		String json = mapper.writeValueAsString(new Sample(42L, 52L, "private@example.org"));
		assertThat(json).doesNotContain("email", "private@example.org");
	}
}
