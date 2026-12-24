package com.lucidx.system.adapter.web;

import java.nio.charset.StandardCharsets;

import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.vo.FilePreview;
import com.lucidx.system.app.vo.FileVO;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FileControllerWebTest {
	private final FileService files = mock(FileService.class);

	private final FileController controller = new FileController(this.files);

	@Test
	void detailReturnsOnlyMetadata() {
		FileVO metadata = new FileVO(42L, "sample.txt", "text/plain", 4L, "a".repeat(64));
		when(this.files.detail(42L)).thenReturn(metadata);

		assertThat(this.controller.detail(42L).data()).isEqualTo(metadata);
		verify(this.files).detail(42L);
	}

	@Test
	void previewUsesSafeInlineHeadersAndVerifiedBytes() throws Exception {
		byte[] bytes = "safe".getBytes(StandardCharsets.UTF_8);
		FileVO metadata = new FileVO(42L, "sample.txt", "text/plain", bytes.length, "a".repeat(64));
		when(this.files.preview(42L)).thenReturn(new FilePreview(metadata, bytes));
		MockMvc mvc = MockMvcBuilders.standaloneSetup(this.controller).build();

		mvc.perform(get("/system/file/42/preview"))
			.andExpect(status().isOk())
			.andExpect(content().contentType(new MediaType("text", "plain", StandardCharsets.UTF_8)))
			.andExpect(content().bytes(bytes))
			.andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("Content-Security-Policy",
				"default-src 'none'; style-src 'unsafe-inline'; img-src data:; sandbox"))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
				org.hamcrest.Matchers.allOf(org.hamcrest.Matchers.startsWith("inline;"),
					org.hamcrest.Matchers.containsString("sample.txt"))));
	}
}
