package com.lucidx.toolkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.lucidx.toolkit.ConfigCatalog.EnvironmentVariable;
import com.lucidx.toolkit.ConfigCatalog.SecretKind;

/**
 * 读取和校验环境变量文件；错误信息只包含变量名，不回显变量值。
 */
final class EnvironmentFile {

	private EnvironmentFile() {
	}

	static Map<String, String> read(Path path) throws IOException {
		List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
		Map<String, String> values = new LinkedHashMap<>();
		for (int index = 0; index < lines.size(); index++) {
			String line = lines.get(index);
			if (index == 0 && line.startsWith("\uFEFF")) {
				line = line.substring(1);
			}
			String trimmed = line.trim();
			if (trimmed.isEmpty() || trimmed.startsWith("#")) {
				continue;
			}
			int separator = trimmed.indexOf('=');
			if (separator <= 0) {
				throw new IllegalArgumentException("环境文件第 " + (index + 1) + " 行格式错误");
			}
			String name = trimmed.substring(0, separator).trim();
			if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
				throw new IllegalArgumentException("环境文件第 " + (index + 1) + " 行变量名无效");
			}
			String value = trimmed.substring(separator + 1).trim();
			if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
				value = value.substring(1, value.length() - 1);
			}
			if (values.putIfAbsent(name, value) != null) {
				throw new IllegalArgumentException("环境变量重复：" + name);
			}
		}
		return Map.copyOf(values);
	}

	static List<String> validate(Map<String, String> values, boolean production) {
		List<String> problems = new ArrayList<>();
		for (EnvironmentVariable variable : ConfigCatalog.variables()) {
			String value = values.get(variable.name());
			boolean required = variable.required() || production && variable.productionRequired();
			if (required && isBlank(value)) {
				problems.add("缺少必填变量 " + variable.name());
				continue;
			}
			if (variable.sensitive() && !isBlank(value)) {
				validateSecret(variable, value, problems);
			}
		}
		if (production) {
			validateProduction(values, problems);
		}
		return problems;
	}

	private static void validateSecret(
		EnvironmentVariable variable,
		String value,
		List<String> problems
	) {
		if (variable.secretKind() == SecretKind.MASTER_KEY) {
			validateMasterKey(variable.name(), value, problems);
			return;
		}
		if (value.length() < 32 || value.chars().anyMatch(Character::isWhitespace)) {
			problems.add("敏感变量长度或格式不正确 " + variable.name());
		}
	}

	private static void validateMasterKey(String name, String value, List<String> problems) {
		try {
			if (Base64.getDecoder().decode(value).length != 32) {
				problems.add("敏感变量长度或格式不正确 " + name);
			}
		}
		catch (IllegalArgumentException ignored) {
			problems.add("敏感变量长度或格式不正确 " + name);
		}
	}

	private static void validateProduction(Map<String, String> values, List<String> problems) {
		requireHttps(values, "AUTH_ISSUER", problems);
		requireHttps(values, "AUTH_WEB_REDIRECT_URI", problems);
		requireHttps(values, "AUTH_WEB_POST_LOGOUT_URI", problems);
		requireHttps(values, "BFF_AUTH_REDIRECT_URI", problems);
		requireCondition(values, "BFF_COOKIE_SECURE", "true", problems);
		requireCondition(values, "AUDIT_REDIS_DURABILITY_CONFIRMED", "true", problems);
		requirePrefix(values, "BFF_SESSION_COOKIE_NAME", "__Host-", problems);
		requireFalse(values, "AUTH_PASSWORD_GRANT_ENABLED", problems);
		validateOrigins(values.get("BFF_ALLOWED_ORIGINS"), problems);
	}

	private static void requireHttps(Map<String, String> values, String name, List<String> problems) {
		String value = values.get(name);
		if (isBlank(value) || !value.startsWith("https://")) {
			problems.add("生产变量必须配置为 HTTPS " + name);
		}
	}

	private static void requireCondition(
		Map<String, String> values,
		String name,
		String expected,
		List<String> problems
	) {
		String value = values.get(name);
		if (isBlank(value) || !expected.equalsIgnoreCase(value)) {
			problems.add("生产变量取值不符合要求 " + name);
		}
	}

	private static void requireFalse(Map<String, String> values, String name, List<String> problems) {
		String value = values.get(name);
		if (!isBlank(value) && !"false".equalsIgnoreCase(value)) {
			problems.add("生产变量必须关闭 " + name);
		}
	}

	private static void requirePrefix(
		Map<String, String> values,
		String name,
		String prefix,
		List<String> problems
	) {
		String value = values.get(name);
		if (isBlank(value) || !value.startsWith(prefix)) {
			problems.add("生产变量前缀不符合要求 " + name);
		}
	}

	private static void validateOrigins(String value, List<String> problems) {
		if (isBlank(value)) {
			problems.add("生产变量必须配置精确 HTTPS 来源 BFF_ALLOWED_ORIGINS");
			return;
		}
		for (String origin : value.split(",")) {
			String trimmed = origin.trim();
			if (!trimmed.startsWith("https://") || trimmed.contains("*")) {
				problems.add("生产变量必须使用精确 HTTPS 来源 BFF_ALLOWED_ORIGINS");
				return;
			}
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
