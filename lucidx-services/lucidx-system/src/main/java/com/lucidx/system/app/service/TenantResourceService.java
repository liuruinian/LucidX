package com.lucidx.system.app.service;

import java.util.List;
import java.util.Set;

/**
 * 企业权限池用例：池子是租户可用资源的上限。
 */
public interface TenantResourceService {

    /**
     * 池子里的资源主键（含 DIR/MENU/BUTTON/API）
     */
    Set<Long> poolResourceIds(long tenantId);

    /**
     * 授给企业权限池（写时展开）：勾选节点 → 闭包 → 覆盖替换。
     *
     * <p>企业租户不能拿到平台专属（scope=P）资源；平台租户可拿全部。
     * 池子变化会让该租户令牌失效（递增会话版本）。</p>
     *
     * @return 落库后池子里的资源数量
     */
    int grant(long tenantId, List<Long> selectedIds);
}
