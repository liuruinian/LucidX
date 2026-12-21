package com.lucidx.common.logging.logbook;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.lucidx.common.permission.SensitiveLogSanitizer;
import org.zalando.logbook.BodyFilter;
import org.zalando.logbook.QueryFilter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * 日志没有原文特权。JSON 递归隐藏敏感键；CSV、未知或不能解析的请求体整体省略。
 */
public final class SensitiveLogbookFilter implements BodyFilter, QueryFilter {
	private final ObjectMapper mapper = new ObjectMapper();

	@Override
	public String filter(String contentType, String body) {
		if (body == null || body.isEmpty()) {
			return body;
		}
		if (body.length() > 1_048_576 || contentType == null) {
			return SensitiveLogSanitizer.HIDDEN;
		}
		String type = contentType.toLowerCase(Locale.ROOT);
		if (type.contains("application/x-www-form-urlencoded")) {
			return filter(body);
		}
		if (!type.contains("json")) {
			return SensitiveLogSanitizer.HIDDEN;
		}
		try {
			return this.mapper.writeValueAsString(protect(this.mapper.readTree(body), 0));
		}
		catch (Exception ex) {
			return SensitiveLogSanitizer.HIDDEN;
		}
	}

	private JsonNode protect(JsonNode node, int depth) {
		if (node == null || depth > 64) {
			return StringNode.valueOf(SensitiveLogSanitizer.HIDDEN);
		}
		if (node.isObject()) {
			ObjectNode object = (ObjectNode) node;
			List<String> names = new ArrayList<String>();
			names.addAll(object.propertyNames());
			for (String name : names) {
				object.set(name, SensitiveLogSanitizer.sensitiveKey(name)
					? StringNode.valueOf(SensitiveLogSanitizer.HIDDEN) : protect(object.get(name), depth + 1));
			}
		}
		else if (node.isArray()) {
			ArrayNode array = (ArrayNode) node;
			for (int index = 0; index < array.size(); index++) {
				array.set(index, protect(array.get(index), depth + 1));
			}
		}
		else if (node.isString()) {
			return StringNode.valueOf(SensitiveLogSanitizer.message(node.asString()));
		}
		return node;
	}

	@Override
	public String filter(String query) {
		if (query == null || query.isEmpty()) {
			return query;
		}
		try {
			List<String> result = new ArrayList<String>();
			for (String pair : query.split("&")) {
				int split = pair.indexOf('=');
				String key = URLDecoder.decode(split < 0 ? pair : pair.substring(0, split), StandardCharsets.UTF_8);
				String value = split < 0 ? "" : URLDecoder.decode(pair.substring(split + 1), StandardCharsets.UTF_8);
				String protectedValue = SensitiveLogSanitizer.sensitiveKey(key) ? SensitiveLogSanitizer.HIDDEN
					: SensitiveLogSanitizer.message(value);
				result.add(URLEncoder.encode(key, StandardCharsets.UTF_8) + "=" + URLEncoder
						.encode(protectedValue, StandardCharsets.UTF_8));
			}
			return String.join("&", result);
		}
		catch (IllegalArgumentException ex) {
			return SensitiveLogSanitizer.HIDDEN;
		}
	}
}
