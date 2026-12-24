package com.lucidx.system.domain.model.entity;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.imageio.ImageIO;

import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileUploadTest {
	@Test
	void verifiesActualSizeMimeAndDigestAndDoesNotExposeTheBuffer() throws IOException {
		byte[] bytes = "abc".getBytes(StandardCharsets.UTF_8);
		FileUpload upload = FileUpload.read("资料.txt", "text/plain", bytes.length, new ByteArrayInputStream(bytes));

		assertThat(upload.fileName()).isEqualTo("资料.txt");
		assertThat(upload.mediaType()).isEqualTo("text/plain");
		assertThat(upload.sha256()).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
		assertThat(upload.size()).isEqualTo(3);
		assertThat(upload.open().readAllBytes()).isEqualTo(bytes);
		for (String type : List.of("png", "jpeg")) {
			ByteArrayOutputStream output = new ByteArrayOutputStream();
			ImageIO.write(new BufferedImage(2, 3, BufferedImage.TYPE_INT_RGB), type, output);

			FileUpload image = FileUpload.read("sample." + type, "image/" + type, output.size(),
					new ByteArrayInputStream(output.toByteArray()));

			assertThat(image.size()).isEqualTo(output.size());
		}
	}

	@Test
	void rejectsTraversalForgedContentAndSizeLimitsRegardlessOfDeclaredSize() {
		byte[] text = "valid".getBytes(StandardCharsets.UTF_8);
		for (String name : new String[]{null, "", "../a.txt", "a/b.txt", "a\\b.txt", "C:a.txt",
				"..txt", "f\r\n.txt", "ok.html",
			"a%2fb.txt", "x".repeat(180) + ".txt"}) {
			reject(name, "text/plain", text.length, text);
		}
		reject("x.txt", "application/octet-stream", text.length, text);
		reject("sample.png", "image/png", text.length, text);
		reject("sample.jpg", "image/jpeg", text.length, text);
		reject("x.txt", "text/plain", 2, new byte[]{0, 1});
		reject("x.txt", "text/plain", 2, new byte[]{(byte) 0xc3, 0x28});
		reject("x.txt", "text/plain", 0, new byte[0]);
		reject("x.txt", "text/plain", 1, text);
		reject("x.txt", "text/plain", FileUpload.MAX_BYTES + 1, text);
		reject("x.txt", "text/plain", 1, new byte[FileUpload.MAX_BYTES + 1]);
	}

	@Test
	void validatesStoredPreviewContentWithStrictUtf8AndSupportedMediaTypes() {
		byte[] text = "safe <script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
		FileUpload.validatePreview(text, "text/plain");

		assertThatThrownBy(() -> FileUpload.validatePreview(new byte[]{(byte) 0xc3, 0x28}, "text/plain"))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> FileUpload.validatePreview(text, "text/html"))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> FileUpload.validatePreview(text, "image/svg+xml"))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> FileUpload.validatePreview(new byte[0], "text/plain"))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> FileUpload.validatePreview(new byte[FileUpload.MAX_BYTES + 1], "text/plain"))
			.isInstanceOf(ServiceException.class);
	}

	private void reject(String name, String type, int size, byte[] bytes) {
		ByteArrayInputStream input = new ByteArrayInputStream(bytes);

		assertThatThrownBy(() -> FileUpload.read(name, type, size, input)).isInstanceOf(ServiceException.class);
	}
}
