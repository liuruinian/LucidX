package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;

import java.util.Objects;

/**
 * 字典项实体。
 *
 * <p>是否受保护取决于所属类型是否为系统内置类型，因此删除与修改值的方法
 * 显式接收 {@code systemType}，避免把持久化细节或临时字段塞进实体。</p>
 */
public class DictItem {

    private final Long id;
    private final String typeCode;
    private final String label;
    private final String value;
    private final int sortNo;
    private final String status;
    private final String remark;

    private DictItem(Long id, String typeCode, String label, String value, int sortNo,
                     String status, String remark) {
        this.id = id;
        this.typeCode = typeCode;
        this.label = label;
        this.value = value;
        this.sortNo = sortNo;
        this.status = status;
        this.remark = remark;
    }

    public static DictItem create(Long id, String typeCode, String label, String value,
                                  int sortNo, String remark) {
        return new DictItem(id, normalizeTypeCode(typeCode), normalizeText(label, "标签", 128, false),
                normalizeText(value, "值", 128, false), normalizeSort(sortNo),
                LxConstants.STATUS_ACTIVE, normalizeRemark(remark));
    }

    public static DictItem restore(Long id, String typeCode, String label, String value,
                                   int sortNo, String status, String remark) {
        return new DictItem(id, typeCode, label, value, sortNo, status, remark);
    }

    public DictItem update(String newLabel, String newValue, int newSortNo, String newRemark,
                           boolean systemType) {
        String normalizedValue = normalizeText(newValue, "值", 128, false);
        if (systemType && !Objects.equals(value, normalizedValue)) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "系统内置字典项不允许修改值: " + typeCode + "=" + value);
        }
        return new DictItem(id, typeCode, normalizeText(newLabel, "标签", 128, false),
                normalizedValue, normalizeSort(newSortNo), status, normalizeRemark(newRemark));
    }

    public DictItem changeStatus(String targetStatus) {
        return new DictItem(id, typeCode, label, value, sortNo, normalizeStatus(targetStatus), remark);
    }

    public void checkDeletable(boolean systemType) {
        if (systemType) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "系统内置字典项不允许删除: " + typeCode + "=" + value);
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

    public String getLabel() {
        return label;
    }

    public String getValue() {
        return value;
    }

    public int getSortNo() {
        return sortNo;
    }

    public String getStatus() {
        return status;
    }

    public String getRemark() {
        return remark;
    }

    private static String normalizeTypeCode(String typeCode) {
        String normalized = typeCode == null ? "" : typeCode.trim();
        if (!normalized.matches("^[a-z][a-z0-9_]{2,63}$")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "字典类型编码无效: " + typeCode);
        }
        return normalized;
    }

    private static String normalizeText(String value, String field, int maxLength, boolean allowEmpty) {
        if (value == null) {
            if (allowEmpty) {
                return null;
            }
            throw new ServiceException(ErrorCode.PARAM_INVALID, field + "不能为空");
        }
        String trimmed = value.trim();
        if (!allowEmpty && trimmed.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, field + "不能为空");
        }
        if (trimmed.length() > maxLength) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, field + "不能超过 " + maxLength + " 字符");
        }
        return trimmed;
    }

    private static int normalizeSort(int sortNo) {
        if (sortNo < 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "排序不能小于 0");
        }
        return sortNo;
    }

    private static String normalizeRemark(String remark) {
        if (remark == null) {
            return null;
        }
        String trimmed = remark.trim();
        if (trimmed.length() > 255) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "备注不能超过 255 字符");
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
        return other instanceof DictItem item && Objects.equals(id, item.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}

