package com.lucidx.ai.infrastructure.mcp;

import java.util.Map;

/** Minimal allowlist validator for MCP object schemas before tool execution. */
public final class McpToolSchemaValidator {
	private McpToolSchemaValidator() { }

	public static void validate(Map<String, Object> schema, Map<String, Object> arguments) {
		if (schema == null || arguments == null || !"object".equals(schema.get("type"))) {
			throw new IllegalArgumentException("MCP Schema 必须是 object");
		}
		Object required = schema.get("required");
		if (required instanceof Iterable<?> fields) {
			for (Object field : fields) {
				if (!arguments.containsKey(String.valueOf(field))) {
					throw new IllegalArgumentException("MCP 缺少必填参数");
				}
			}
		}
		Object properties = schema.get("properties");
		if (properties instanceof Map<?, ?> propertyMap) {
			for (String key : arguments.keySet()) {
				Object property = propertyMap.get(key);
				if (property == null) {
					throw new IllegalArgumentException("MCP 参数不在 Schema 中");
				}
				if (property instanceof Map<?, ?> descriptor && descriptor.get("type") instanceof String type
						&& !matches(type, arguments.get(key))) {
					throw new IllegalArgumentException("MCP 参数类型不匹配");
				}
			}
		}
	}

	private static boolean matches(String type, Object value) {
		return switch (type) {
			case "string" -> value instanceof String;
			case "number", "integer" -> value instanceof Number;
			case "boolean" -> value instanceof Boolean;
			case "object" -> value instanceof Map<?, ?>;
			case "array" -> value instanceof Iterable<?>;
			default -> false;
		};
	}
}
