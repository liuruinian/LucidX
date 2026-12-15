package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.R;
import com.lucidx.system.app.service.UserQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户内部契约实现（auth 登录/刷新令牌）。
 *
 * <p>这是整个服务里唯一会把 {@code passwordHash} 送出去的出口：路径固定为
 * {@code /internal/system/user/**}，网关不转发，服务侧再由 {@code InternalTokenFilter} 校验共享令牌。</p>
 */
@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/user")
public class InternalUserController implements RemoteUserService {

    private final UserQueryService userQueryService;

    public InternalUserController(UserQueryService userQueryService) {
        this.userQueryService = userQueryService;
    }

    @Override
    @GetMapping("/auth")
    public R<UserAuthSnapshotDTO> findForAuthentication(@RequestParam("tenantCode") String tenantCode,
                                                        @RequestParam("username") String username) {
        return R.ok(userQueryService.snapshotForAuthentication(tenantCode, username));
    }

    @Override
    @GetMapping("/{userId}")
    public R<UserAuthSnapshotDTO> findById(@PathVariable("userId") Long userId) {
        return R.ok(userQueryService.snapshotById(userId));
    }
}
