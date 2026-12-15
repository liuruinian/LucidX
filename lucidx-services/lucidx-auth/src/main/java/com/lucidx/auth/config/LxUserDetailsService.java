package com.lucidx.auth.config;

import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.R;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 授权码流程（浏览器表单登录）的用户加载器。
 *
 * <p>表单只有一个用户名输入框，而 LucidX 的用户名只在租户内唯一，因此约定输入
 * {@code 企业编码:用户名}（如 {@code platform:admin}）。密码校验由 DaoAuthenticationProvider
 * 拿返回的哈希与表单口令比对，本类不接触明文。</p>
 */
public class LxUserDetailsService implements UserDetailsService {

    private final RemoteTenantService remoteTenantService;
    private final RemoteUserService remoteUserService;

    public LxUserDetailsService(RemoteTenantService remoteTenantService, RemoteUserService remoteUserService) {
        this.remoteTenantService = remoteTenantService;
        this.remoteUserService = remoteUserService;
    }

    @Override
    public UserDetails loadUserByUsername(String combinedUsername) throws UsernameNotFoundException {
        if (combinedUsername == null) {
            throw new UsernameNotFoundException("用户名为空");
        }
        int separator = combinedUsername.indexOf(':');
        if (separator <= 0 || separator == combinedUsername.length() - 1) {
            throw new UsernameNotFoundException("用户名格式应为 企业编码:用户名");
        }
        String tenantCode = combinedUsername.substring(0, separator).trim();
        String username = combinedUsername.substring(separator + 1).trim();

        R<TenantInfoDTO> tenantResult = remoteTenantService.findByCode(tenantCode);
        if (!tenantResult.isSuccess() || tenantResult.data() == null
                || !tenantResult.data().usable(OffsetDateTime.now())) {
            throw new UsernameNotFoundException("租户不可用");
        }
        R<UserAuthSnapshotDTO> userResult = remoteUserService.findForAuthentication(tenantCode, username);
        if (!userResult.isSuccess() || userResult.data() == null || !userResult.data().active()) {
            throw new UsernameNotFoundException("用户不存在或已停用");
        }
        UserAuthSnapshotDTO snapshot = userResult.data();
        return User.withUsername(combinedUsername)
                .password(snapshot.passwordHash())
                .authorities(List.of())
                .build();
    }
}
