package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;

import java.util.Objects;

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

    /** 从持久化层重建，不做业务校验。 */
    public static DictType restore(Long id, String typeCode, String typeName, String description,
                                   boolean systemFlag, String status) {
        return new DictType(id, typeCode, typeName, description, systemFlag, status);
    }

    public DictType updateProfile(String newName, String newDescription) {
        return new DictType(id, typeCode, normalizeName(newName),
                normalizeDescription(newDescription), systemFlag, status);
    }

    public DictType changeStatus(String targetStatus) {
        return new DictType(id, typeCode, typeName, description, systemFlag, normalizeStatus(targetStatus));
    }

    public void checkDeletable() {
        if (systemFlag) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "系统内置字典类型不允许删除: " + typeCode);
        }
    }

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equals(status);
    }

    public Long getId() {
        return id;
    }

    public String getTypeCode() {
        return typeCode;
    }

    public String getTypeName() {
        return typeName;
    }

    public String getDescription() {
        return description;
    }

    public boolean isSystemFlag() {
        return systemFlag;
    }

    public String getStatus() {
        return status;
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

    private static String normalizeDescription(String description) {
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

    @Override
    public boolean equals(Object other) {
        return other instanceof DictType type && Objects.equals(id, type.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}

