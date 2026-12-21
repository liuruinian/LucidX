package com.lucidx.system.domain.model.entity;

import java.util.Objects;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import org.jspecify.annotations.Nullable;

/**
 * 字典类型聚合根。
 *
 * <p>类型编码是稳定身份，创建后不可修改；系统内置类型额外禁止删除。</p>
 */
public class DictType {

	private final Long id;
	private final String typeCode;
	private final String typeName;
	private final String description;
	private final boolean systemFlag;
	private final String status;

	private DictType(Long id, String typeCode, String typeName, String description,
			boolean systemFlag, String status) {
		this.id = id;
		this.typeCode = typeCode;
		this.typeName = typeName;
		this.description = description;
		this.systemFlag = systemFlag;
		this.status = status;
	}

	public static DictType create(Long id, String typeCode, String typeName, String description) {
		return new DictType(id, normalizeCode(typeCode), normalizeName(typeName),
			normalizeDescription(description), false, LxConstants.STATUS_ACTIVE);
	}

	/**
	 * 从持久化层重建，不做业务校验。
	 */
	public static DictType restore(Long id, String typeCode, String typeName, String description,
			boolean systemFlag, String status) {
		return new DictType(id, typeCode, typeName, description, systemFlag, status);
	}

	private static String normalizeCode(String typeCode) {
		String normalized = typeCode == null ? "" : typeCode.trim();
		if (!normalized.matches("^[a-z][a-z0-9_]{2,63}$")) {
			throw new ServiceException(ErrorCode.PARAM_INVALID,
				"字典类型编码必须是小写字母开头、仅含小写字母/数字/下划线，长度 3~64");
		}
		return normalized;
	}

	private static String normalizeName(String typeName) {
		if (typeName == null || typeName.isBlank() || typeName.length() > 128) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "字典类型名称不能为空且不超过 128 字符");
		}
		return typeName.trim();
	}

	private static @Nullable String normalizeDescription(@Nullable String description) {
		if (description == null) {
			return null;
		}
		String trimmed = description.trim();
		if (trimmed.length() > 255) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "字典类型说明不能超过 255 字符");
		}
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static String normalizeStatus(String status) {
		String target = status == null ? "" : status.trim().toUpperCase();
		if (!LxConstants.STATUS_ACTIVE.equals(target) && !LxConstants.STATUS_DISABLED.equals(target)) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
		}
		return target;
	}

	public DictType updateProfile(String newName, String newDescription) {
		return new DictType(this.id, this.typeCode, normalizeName(newName),
			normalizeDescription(newDescription), this.systemFlag, this.status);
	}

	public DictType changeStatus(String targetStatus) {
		return new DictType(this.id, this.typeCode, this.typeName, this.description, this.systemFlag,
				normalizeStatus(targetStatus));
	}

	public void checkDeletable() {
		if (this.systemFlag) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"系统内置字典类型不允许删除: " + this.typeCode);
		}
	}

	public boolean active() {
		return LxConstants.STATUS_ACTIVE.equals(this.status);
	}

	public Long getId() {
		return this.id;
	}

	public String getTypeCode() {
		return this.typeCode;
	}

	public String getTypeName() {
		return this.typeName;
	}

	public String getDescription() {
		return this.description;
	}

	public boolean isSystemFlag() {
		return this.systemFlag;
	}

	public String getStatus() {
		return this.status;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof DictType type && Objects.equals(this.id, type.id);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(this.id);
	}
}
