package com.lucidx.common.logging.logbook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.lucidx.common.permission.SensitiveLogSanitizer;
import org.zalando.logbook.BodyFilter;
import org.zalando.logbook.QueryFilter;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

/**
 * 日志没有原文特权。JSON 递归隐藏敏感键；CSV、未知或不能解析的请求体整体省略。
 */
public final class SensitiveLogbookFilter implements BodyFilter, QueryFilter {
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String filter(String contentType, String body) {
        if (body == null || body.isEmpty()) return body;
        if (body.length() > 1_048_576 || contentType == null) return SensitiveLogSanitizer.HIDDEN;
        String type = contentType.toLowerCase(Locale.ROOT);
        if (type.contains("application/x-www-form-urlencoded")) return filter(body);
        if (!type.contains("json")) return SensitiveLogSanitizer.HIDDEN;
        try {
            return mapper.writeValueAsString(protect(mapper.readTree(body), 0));
        } catch (Exception ex) {
            return SensitiveLogSanitizer.HIDDEN;
        }
    }

    private JsonNode protect(JsonNode node, int depth) {
        if (node == null || depth > 64) return TextNode.valueOf(SensitiveLogSanitizer.HIDDEN);
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            var names = new ArrayList<String>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names)
                object.set(name, SensitiveLogSanitizer.sensitiveKey(name)
                    ? TextNode.valueOf(SensitiveLogSanitizer.HIDDEN) : protect(object.get(name), depth + 1));
        } else if (node.isArray()) {
            var array = (com.fasterxml.jackson.databind.node.ArrayNode) node;
            for (int i = 0; i < array.size(); i++) array.set(i, protect(array.get(i), depth + 1));
        } else if (node.isTextual()) return TextNode.valueOf(SensitiveLogSanitizer.message(node.asText()));
        return node;
    }

    @Override
    public String filter(String query) {
        if (query == null || query.isEmpty()) return query;
        try {
            var result = new ArrayList<String>();
            for (String pair : query.split("&")) {
                int split = pair.indexOf('=');
                String key = URLDecoder.decode(split < 0 ? pair : pair.substring(0, split), StandardCharsets.UTF_8);
                String value = split < 0 ? "" : URLDecoder.decode(pair.substring(split + 1), StandardCharsets.UTF_8);
                String protectedValue = SensitiveLogSanitizer.sensitiveKey(key) ? SensitiveLogSanitizer.HIDDEN
                    : SensitiveLogSanitizer.message(value);
                result.add(URLEncoder.encode(key, StandardCharsets.UTF_8) + "=" + URLEncoder.encode(protectedValue, StandardCharsets.UTF_8));
            }
            return String.join("&", result);
        } catch (IllegalArgumentException ex) {
            return SensitiveLogSanitizer.HIDDEN;
        }
    }
}
