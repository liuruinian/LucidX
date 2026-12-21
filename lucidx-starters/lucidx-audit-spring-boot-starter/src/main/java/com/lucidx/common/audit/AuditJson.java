package com.lucidx.common.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * 固定事件结构及排序后的元数据产生稳定摘要，不能将业务 DTO 当作审计载荷。
 */
public final class AuditJson {
	private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(new JavaTimeModule())
		.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

	private AuditJson() {
	}

	public static String encode(AuditEvent event) {
		try {
			return MAPPER.writeValueAsString(event);
		}
		catch (JsonProcessingException error) {
			throw new IllegalArgumentException("审计事件编码失败", error);
		}
	}

	public static AuditEvent decode(String value) {
		if (value == null || value.length() > 8192) {
			throw new IllegalArgumentException("审计事件超出上限");
		}
		try {
			return MAPPER.readValue(value, AuditEvent.class);
		}
		catch (JsonProcessingException error) {
			throw new IllegalArgumentException("审计事件格式不正确", error);
		}
	}

	public static String digest(AuditEvent event) {
		return hash(encode(event));
	}

	public static String hash(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException error) {
			throw new IllegalStateException("摘要算法不可用", error);
		}
	}
}
