package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.util.Objects;

/**
 * 产品包（全局套餐模板）聚合根。
 *
 * <p>产品包只描述套餐本身与资源闭包引用；资源闭包单独存在
 * {@code lx_sys_product_package_resource}，由应用层写时展开并校验。</p>
 *
 * <p>编码与名称全局唯一，编码创建后不可修改：它用于审计、日志与后续接口引用，
 * 编辑只改资料字段，避免历史记录对不上号。</p>
 */
public class ProductPackage {

    private static final String CODE_PATTERN = "^[a-z][a-z0-9_-]{1,63}$";
    private static final int MAX_NAME_LENGTH = 128;
    private static final int MAX_REMARK_LENGTH = 500;

    private final Long id;
    private final String packageCode;
    private final String packageName;
    private final String remark;

    private ProductPackage(Long id, String packageCode, String packageName, String remark) {
        this.id = id;
        this.packageCode = packageCode;
        this.packageName = packageName;
        this.remark = remark;
    }

    public static ProductPackage create(Long id, String packageCode, String packageName, String remark) {
        validateCode(packageCode);
        validateName(packageName);
        return new ProductPackage(id, packageCode, packageName, normalizeRemark(remark));
    }

    /**
     * 从持久化层重建：不做业务校验
     */
    public static ProductPackage restore(Long id, String packageCode, String packageName, String remark) {
        return new ProductPackage(id, packageCode, packageName, remark == null ? "" : remark);
    }

    private static void validateCode(String packageCode) {
        if (packageCode == null || !packageCode.matches(CODE_PATTERN)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                "产品包编码必须是小写字母开头、仅含小写字母/数字/下划线/中划线，长度 2~64");
        }
    }

    private static void validateName(String packageName) {
        if (packageName == null || packageName.isBlank() || packageName.length() > MAX_NAME_LENGTH) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "产品包名称不能为空且不超过 128 字符");
        }
    }

    private static String normalizeRemark(String remark) {
        if (remark == null) {
            return "";
        }
        String trimmed = remark.trim();
        if (trimmed.length() > MAX_REMARK_LENGTH) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "产品包备注不超过 500 字符");
        }
        return trimmed;
    }

    /**
     * 修改资料：编码不可变
     */
    public ProductPackage updateProfile(String newName, String newRemark) {
        validateName(newName);
        return new ProductPackage(id, packageCode, newName, normalizeRemark(newRemark));
    }

    public Long getId() {
        return id;
    }

    public String getPackageCode() {
        return packageCode;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getRemark() {
        return remark;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ProductPackage productPackage && Objects.equals(id, productPackage.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
