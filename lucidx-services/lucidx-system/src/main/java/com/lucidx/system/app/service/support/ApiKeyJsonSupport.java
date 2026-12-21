package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.value.UpstreamNode;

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

	public void validateExtJson(String extJson) {
		if (extJson == null || extJson.isBlank()) {
			return;
		}
		try {
			JsonNode node = this.objectMapper.readTree(extJson);
			if (!node.isObject()) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 必须是对象");
			}
			int bytes = extJson.getBytes(StandardCharsets.UTF_8).length;
			if (bytes > 8192) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 不能超过 8192 字节");
			}
		}
		catch (JsonProcessingException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 不是合法 JSON");
		}
	}

	public String writeNullIfEmpty(List<String> values) {
		if (values == null || values.isEmpty()) {
			return null;
		}
		try {
			return this.objectMapper.writeValueAsString(values);
		}
		catch (JsonProcessingException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 序列化失败");
		}
	}

	public String writeNodes(List<UpstreamNode> nodes) {
		try {
			return this.objectMapper.writeValueAsString(nodes);
		}
		catch (JsonProcessingException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点序列化失败");
		}
	}

	public List<String> readHosts(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			return this.objectMapper.readValue(json, STRING_LIST);
		}
		catch (JsonProcessingException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 解析失败");
		}
	}

	public List<UpstreamNode> readNodes(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			return this.objectMapper.readValue(json, NODE_LIST);
		}
		catch (JsonProcessingException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点解析失败");
		}
	}
}
