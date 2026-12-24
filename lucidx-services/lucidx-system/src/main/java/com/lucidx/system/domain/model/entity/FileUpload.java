package com.lucidx.system.domain.model.entity;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

/**
 * 仅接受小型文本、PNG 和 JPEG。原名只用于展示，绝不参与对象寻址。
 */
public final class FileUpload {
	public static final int MAX_BYTES = 4 * 1024 * 1024;

	private static final long MAX_PIXELS = 4_000_000L;

	private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} _().-]*\\.[a-zA-Z]{3,4}");

	private final String fileName;

	private final String mediaType;

	private final byte[] content;

	private FileUpload(String fileName, String mediaType, byte[] content) {
		this.fileName = fileName;
		this.mediaType = mediaType;
		this.content = content;
	}

	public static FileUpload read(String name, String mime, long declaredSize, InputStream source) {
		if (name == null || name.length() > 180 || name.contains("..") || !NAME.matcher(name).matches()) {
			throw ServiceException.paramInvalid("文件名无效");
		}
		if (declaredSize < 1 || declaredSize > MAX_BYTES) {
			throw ServiceException.paramInvalid("文件不能为空或超过 4 MiB");
		}
		String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		String expected = switch (extension) {
			case "txt" -> "text/plain";
			case "png" -> "image/png";
			case "jpg", "jpeg" -> "image/jpeg";
			default -> throw ServiceException.paramInvalid("文件类型不受支持");
		};
		if (!expected.equals(mime)) {
			throw ServiceException.paramInvalid("声明类型与扩展名不一致");
		}

		try {
			byte[] bytes = source.readNBytes((int) declaredSize + 1);
			if (bytes.length != declaredSize) {
				throw ServiceException.paramInvalid("文件实际长度不匹配");
			}
			if ("text/plain".equals(mime)) {
				checkText(bytes);
			}
			else {
				checkImage(bytes, mime.substring("image/".length()));
			}
			return new FileUpload(name, mime, bytes);
		}
		catch (IOException | IllegalArgumentException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "文件无法读取或内容无效", failure);
		}
	}

	public int size() {
		return this.content.length;
	}

	public String fileName() {
		return this.fileName;
	}

	public String mediaType() {
		return this.mediaType;
	}

	public InputStream open() {
		return new ByteArrayInputStream(this.content);
	}

	public String sha256() {
		return sha256(this.content);
	}

	public static String sha256(byte[] content) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException("缺少 SHA-256", failure);
		}
	}

	public static void validatePreview(byte[] content, String mediaType) {
		if (content == null || content.length < 1 || content.length > MAX_BYTES) {
			throw ServiceException.paramInvalid("预览文件不能为空或超过 4 MiB");
		}
		try {
			if ("text/plain".equals(mediaType)) {
				checkText(content);
			}
			else if ("image/png".equals(mediaType) || "image/jpeg".equals(mediaType)) {
				checkImage(content, mediaType.substring("image/".length()));
			}
			else {
				throw ServiceException.paramInvalid("文件类型不支持预览");
			}
		}
		catch (IOException | IllegalArgumentException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "文件预览内容无效", failure);
		}
	}

	private static void checkText(byte[] content) throws IOException {
		CharBuffer text = StandardCharsets.UTF_8.newDecoder()
			.onMalformedInput(CodingErrorAction.REPORT)
			.onUnmappableCharacter(CodingErrorAction.REPORT)
			.decode(ByteBuffer.wrap(content));
		for (int index = 0; index < text.length(); index++) {
			char character = text.charAt(index);
			if (Character.isISOControl(character) && character != '\n' && character != '\r' && character != '\t') {
				throw ServiceException.paramInvalid("文本包含控制字符");
			}
		}
	}

	private static void checkImage(byte[] bytes, String expected) throws IOException {
		try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
			Iterator<ImageReader> candidates = ImageIO.getImageReaders(input);
			if (!candidates.hasNext()) {
				throw ServiceException.paramInvalid("图片签名无效");
			}
			ImageReader reader = candidates.next();
			try {
				reader.setInput(input, true, true);
				if (!expected.equalsIgnoreCase(reader.getFormatName())
					|| (long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
					throw ServiceException.paramInvalid("图片类型不匹配或像素超限");
				}
				reader.read(0).flush();
			}
			finally {
				reader.dispose();
			}
		}
	}
}
