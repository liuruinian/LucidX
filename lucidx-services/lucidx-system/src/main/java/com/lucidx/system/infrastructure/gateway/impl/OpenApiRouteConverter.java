package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.infrastructure.dataobject.OpenApiRouteDO;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Component;

/**
 * OpenAPI 路由 DO 与领域对象互转。
 */
@Component
public class OpenApiRouteConverter {

	private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
	private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
	};
	private static final TypeReference<List<UpstreamNode>> NODE_LIST = new TypeReference<>() {
	};

	public @Nullable OpenApiRoute toDomain(@Nullable OpenApiRouteDO data) {
		if (data == null) {
			return null;
		}
		return OpenApiRoute.restore(
			data.getId(), data.getRouteKey(), data.getRouteName(), data.getModule(),
			data.getHttpMethod(), data.getUri(), readHosts(data.getHosts()),
			readNodes(data.getUpstreamNodes()), data.getHostHeader(),
			Boolean.TRUE.equals(data.getAclEnabled()), data.getStatus(), data.getRemark(),
			data.getSyncStatus(), data.getSyncMessage(), data.getLastSyncAt(),
			data.getVersion() == null ? 0L : data.getVersion(),
			data.getCreatedAt(), data.getUpdatedAt()
		);
	}

	public OpenApiRouteDO toDataObject(OpenApiRoute route) {
		OpenApiRouteDO data = new OpenApiRouteDO();
		data.setId(route.getId());
		data.setRouteKey(route.getRouteKey());
		data.setRouteName(route.getRouteName());
		data.setModule(route.getModule());
		data.setHttpMethod(route.getHttpMethod());
		data.setUri(route.getUri());
		data.setHosts(writeHosts(route.getHosts()));
		data.setUpstreamNodes(writeNodes(route.getUpstreamNodes()));
		data.setHostHeader(route.getHostHeader());
		data.setAclEnabled(route.isAclEnabled());
		data.setStatus(route.getStatus());
		data.setRemark(route.getRemark());
		data.setSyncStatus(route.getSyncStatus());
		data.setSyncMessage(route.getSyncMessage());
		data.setLastSyncAt(route.getLastSyncAt());
		data.setVersion(route.getVersion());
		return data;
	}

	private @Nullable String writeHosts(@Nullable List<String> values) {
		if (values == null || values.isEmpty()) {
			return null;
		}
		try {
			return OBJECT_MAPPER.writeValueAsString(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 序列化失败", failure);
		}
	}

	private String writeNodes(List<UpstreamNode> nodes) {
		try {
			return OBJECT_MAPPER.writeValueAsString(nodes);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点序列化失败", failure);
		}
	}

	private List<String> readHosts(@Nullable String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			List<String> values = OBJECT_MAPPER.readValue(json, STRING_LIST);
			return values == null ? List.of() : List.copyOf(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "路由 hosts 解析失败", failure);
		}
	}

	private List<UpstreamNode> readNodes(@Nullable String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			List<UpstreamNode> values = OBJECT_MAPPER.readValue(json, NODE_LIST);
			return values == null ? List.of() : List.copyOf(values);
		}
		catch (JacksonException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "上游节点解析失败", failure);
		}
	}
}
