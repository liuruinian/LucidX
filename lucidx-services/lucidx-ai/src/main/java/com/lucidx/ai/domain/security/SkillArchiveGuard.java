package com.lucidx.ai.domain.security;

import java.nio.file.Path;
import java.util.Locale;

/** Validate ZIP entry names before an archive is materialized into a tenant workspace. */
public final class SkillArchiveGuard {
	private SkillArchiveGuard() { }

	public static Path safePath(Path root, String entryName) {
		if (entryName == null || entryName.isBlank() || entryName.indexOf('\0') >= 0
				|| entryName.startsWith("/") || entryName.startsWith("\\")) {
			throw new IllegalArgumentException("技能文件路径不安全");
		}
		String normalized = entryName.replace('\\', '/');
		if (normalized.matches("^[A-Za-z]:.*") || normalized.startsWith("../")
				|| normalized.contains("/../") || normalized.equals("..")
				|| normalized.toLowerCase(Locale.ROOT).contains("/./")) {
			throw new IllegalArgumentException("技能文件路径越界");
		}
		Path target = root.resolve(normalized).normalize();
		if (!target.startsWith(root.normalize())) {
			throw new IllegalArgumentException("技能文件路径越界");
		}
		return target;
	}
}
