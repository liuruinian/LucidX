package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.jspecify.annotations.Nullable;

/** 基于页面可编辑字段的并发核对标记。授权与数据范围仍由服务端独立检查。 */
public final class DictRevision {

	private DictRevision() {
	}

	public static String item(DictItem item) {
		return version(item.getId().toString(), item.getTypeCode(), item.getLabel(), item.getValue(),
			Integer.toString(item.getSortNo()), item.getStatus(), Objects.toString(item.getRemark(), ""));
	}

	public static String type(DictType type, long count) {
		return version(type.getId().toString(), type.getTypeCode(), type.getTypeName(), type.getStatus(),
			Objects.toString(type.getDescription(), ""), Boolean.toString(type.isSystemFlag()), Long.toString(count));
	}

	public static void check(String current, @Nullable String expected) {
		if (expected != null && !expected.equals(current)) {
			throw new ServiceException(ErrorCode.CONFLICT, "字典已被其他操作修改，请刷新后重新核对");
		}
	}

	private static String version(String... values) {
		try {
			byte[] content = String.join("\u0000", values).getBytes(StandardCharsets.UTF_8);
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException("无法生成字典版本", failure);
		}
	}
}
