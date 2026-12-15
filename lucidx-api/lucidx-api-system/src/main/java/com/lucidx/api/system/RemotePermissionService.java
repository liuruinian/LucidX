package com.lucidx.api.system;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.fallback.RemotePermissionServiceFallbackFactory;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 权限内部契约：签发令牌时取最终权限集合与会话版本。
 *
 * <p>权限在 JWT 内嵌，运行时不再查库；因此这个接口只在登录/刷新时被调用，
 * 变更权限后靠 {@code sessionVersion} 让旧令牌立即失效。</p>
 */
@FeignClient(
        name = SystemApiConstants.SERVICE_NAME,
        contextId = "remotePermissionService",
        path = SystemApiConstants.INTERNAL_PREFIX + "/permission",
        fallbackFactory = RemotePermissionServiceFallbackFactory.class)
public interface RemotePermissionService {

    /**
     * 一次算全：角色、权限、会话版本。
     *
     * <p>分三次调用会让「角色已变、权限未变」的中间态被打进同一个令牌，
     * 所以这里刻意返回聚合结果。</p>
     */
    @GetMapping("/snapshot")
    R<PermissionSnapshotDTO> loadSnapshot(@RequestParam("tenantId") Long tenantId,
                                          @RequestParam("userId") Long userId);
}
