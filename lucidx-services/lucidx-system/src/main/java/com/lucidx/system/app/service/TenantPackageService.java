package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.TenantPackageBindCmd;
import com.lucidx.system.app.vo.TenantPackageConfigVO;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;

/**
 * 租户产品包配置用例：单租户绑定一个产品包，换包/清空同步权限池与角色超权授权。
 */
public interface TenantPackageService {

    /**
     * 当前租户绑定的产品包与 PACKAGE / MANUAL 权限池
     */
    TenantPackageConfigVO config(long tenantId);

    /**
     * 只读预览换包/清空的影响，不修改任何数据
     */
    TenantPackagePreviewVO preview(long tenantId, TenantPackageBindCmd cmd);

    /**
     * 绑定/解除产品包，写权限池、清理超权角色授权并按需递增会话版本
     */
    TenantPackagePreviewVO bind(long tenantId, TenantPackageBindCmd cmd);
}
