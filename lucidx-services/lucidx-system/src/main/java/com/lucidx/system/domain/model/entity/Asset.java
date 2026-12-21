// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

public record Asset(
    long id,
    String code,
    String name,
    Integer quantity,
    Boolean enabled,
    String email
) {
    public Asset {
        if (id <= 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "主键无效");
        }
        if (code == null || code.isBlank() || code.length() > 64) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "资产编号无效");
        }
        if (name == null || name.isBlank() || name.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "资产名称无效");
        }
        if (quantity == null) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "数量无效");
        }
        if (enabled == null) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "启用无效");
        }
        if (email != null && email.length() > 160) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "联系邮箱无效");
        }
        AssetRules.checkCode(code);
    }

    @Override
    public String toString() {
        return "Asset[id=" + id + "]";
    }
}
