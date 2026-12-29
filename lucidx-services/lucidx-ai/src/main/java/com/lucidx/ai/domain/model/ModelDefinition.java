package com.lucidx.ai.domain.model;

/** Model validation shared by model CRUD and remote model import. */
public final class ModelDefinition {
	private ModelDefinition() { }

	public static void validate(String name, String type) {
		if (name == null || name.isBlank() || name.length() > 255 || name.chars().anyMatch(Character::isWhitespace)) {
			throw new IllegalArgumentException("模型名称不合法");
		}
		if (!"CHAT".equals(type) && !"EMBEDDING".equals(type)) {
			throw new IllegalArgumentException("模型类型不合法");
		}
	}
}
