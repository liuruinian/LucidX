// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 受保护字段在构建响应前按操作投影，隐藏值不会进入响应对象。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssetVO(
    long id,
    String code,
    String name,
    Integer quantity,
    Boolean enabled,
    String email
) {
    @Override
    public String toString() {
        return "AssetVO[id=" + id + "]";
    }
}
