package com.lucidx.system.app.dto;

import lombok.Data;

/**
 * 租户产品包绑定/预览入参：{@code packageId = null} 表示清空产品包。
 */
@Data
public class TenantPackageBindCmd {

    private Long packageId;
}
