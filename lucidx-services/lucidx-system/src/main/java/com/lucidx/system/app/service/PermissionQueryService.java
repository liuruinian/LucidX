package com.lucidx.system.app.service;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;

/**
 * 权限快照用例：签发令牌时一次性算出角色、权限与会话版本。
 *
 * <p>口径：用户启用角色 → 角色授权快照 → 与企业权限池/作用域求交集，取去重后的 {@code perms}。
 * 这是运行期 {@code @PreAuthorize} 的唯一来源，算错或漏算就意味着越权或全员 403。</p>
 */
public interface PermissionQueryService {

    /**
     * @param tenantId 租户主键
     * @param userId   用户主键
     * @throws com.lucidx.common.core.ServiceException 租户或用户不存在时 {@code NOT_FOUND}
     */
    PermissionSnapshotDTO snapshot(long tenantId, long userId);
}
