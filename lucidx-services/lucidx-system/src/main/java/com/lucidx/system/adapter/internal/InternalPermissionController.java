package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.R;
import com.lucidx.system.app.service.PermissionQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限内部契约实现（auth 签发令牌时调用）。
 *
 * <p>一次返回角色、权限与会话版本：分三次调用会把「角色已变、权限未变」的中间态打进同一个令牌。</p>
 */
@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/permission")
public class InternalPermissionController implements RemotePermissionService {

    private final PermissionQueryService permissionQueryService;

    public InternalPermissionController(PermissionQueryService permissionQueryService) {
        this.permissionQueryService = permissionQueryService;
    }

    @Override
    @GetMapping("/snapshot")
    public R<PermissionSnapshotDTO> loadSnapshot(@RequestParam("tenantId") Long tenantId,
                                                 @RequestParam("userId") Long userId) {
        return R.ok(permissionQueryService.snapshot(tenantId, userId));
    }
}
