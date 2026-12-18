package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.R;
import com.lucidx.system.app.service.UserQueryService;
import org.springframework.web.bind.annotation.*;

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
    private final com.lucidx.system.app.service.OidcBindingService oidcBindings;

    public InternalUserController(UserQueryService userQueryService,
                                  com.lucidx.system.app.service.OidcBindingService oidcBindings) {
        this.oidcBindings = oidcBindings;
        this.userQueryService = userQueryService;
    }

    @Override
    @org.springframework.web.bind.annotation.PostMapping("/oidc-binding")
    public R<Long> resolveOidc(@org.springframework.web.bind.annotation.RequestBody OidcIdentity identity) {
        if (identity == null || identity.tenantId() == null) {
            throw new com.lucidx.common.core.ServiceException(com.lucidx.common.core.ErrorCode.PARAM_INVALID, "企业身份绑定参数无效");
        }
        return R.ok(oidcBindings.resolve(identity.tenantId(), identity.issuer(), identity.subject()));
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
