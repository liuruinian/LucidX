package com.lucidx.api.system;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.api.system.fallback.RemoteUserServiceFallbackFactory;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 用户内部契约：认证链路按登录名或主键加载用户快照。
 *
 * <p>返回值里带 BCrypt 哈希，因此这个接口只允许在内部路径上暴露；
 * 网关不转发 {@code /internal/**}，服务侧再校验内部令牌。</p>
 */
@FeignClient(
    name = SystemApiConstants.SERVICE_NAME,
    contextId = "remoteUserService",
    path = SystemApiConstants.INTERNAL_PREFIX + "/user",
    fallbackFactory = RemoteUserServiceFallbackFactory.class)
public interface RemoteUserService {

    @org.springframework.web.bind.annotation.PostMapping("/oidc-binding")
    R<Long> resolveOidc(@org.springframework.web.bind.annotation.RequestBody OidcIdentity identity);

    /**
     * 登录场景：租户编码 + 用户名唯一定位用户。
     *
     * <p>用户名只在租户内唯一，所以 {@code tenantCode} 是必填参数，不能只传用户名。</p>
     */
    @GetMapping("/auth")
    R<UserAuthSnapshotDTO> findForAuthentication(@RequestParam("tenantCode") String tenantCode,
                                                 @RequestParam("username") String username);

    /**
     * 按主键查用户：刷新令牌、会话核对用
     */
    @GetMapping("/{userId}")
    R<UserAuthSnapshotDTO> findById(@PathVariable("userId") Long userId);

    record OidcIdentity(Long tenantId, String issuer, String subject) {
    }
}
