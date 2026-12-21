package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.value.UpstreamNode;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Component;

/**
 * API-Key JSONB 字段与 ext_json 的序列化/校验。
 */
@Component
public class ApiKeyJsonSupport {

	private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
	};
	private static final TypeReference<List<UpstreamNode>> NODE_LIST = new TypeReference<>() {
	};

	private final ObjectMapper objectMapper;

	public ApiKeyJsonSupport(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	public void validateExtJson(@Nullable String extJson) {
		if (extJson == null || extJson.isBlank()) {
			return;
		}
		if (extJson.length() > 8192 || extJson.getBytes(StandardCharsets.UTF_8).length > 8192) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 不能超过 8192 字节");
		}
		try {
			JsonNode node = this.objectMapper.readTree(extJson);
			if (!node.isObject()) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 必须是对象");
			}
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 不是合法 JSON", failure);
		}
	}

	public @Nullable String writeNullIfEmpty(@Nullable List<String> values) {
		if (values == null || values.isEmpty()) {
			return null;
		}
		try {
			return this.objectMapper.writeValueAsString(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 序列化失败", failure);
		}
	}

	public String writeNodes(List<UpstreamNode> nodes) {
		try {
			return this.objectMapper.writeValueAsString(nodes);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点序列化失败", failure);
		}
	}

	public List<String> readHosts(@Nullable String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			List<String> values = this.objectMapper.readValue(json, STRING_LIST);
			return values == null ? List.of() : List.copyOf(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 解析失败", failure);
		}
	}

	public List<UpstreamNode> readNodes(@Nullable String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			List<UpstreamNode> values = this.objectMapper.readValue(json, NODE_LIST);
			return values == null ? List.of() : List.copyOf(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点解析失败", failure);
		}
	}
}
