// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

/** 业务扩展点。外部编号必须在录入时规范化，避免产生仅首尾空格不同的记录。 */
public final class AssetRules {
    private AssetRules() {
    }

    static void checkCode(String code) {
        if (!code.equals(code.strip())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "编号首尾不能包含空格");
        }
    }
}
