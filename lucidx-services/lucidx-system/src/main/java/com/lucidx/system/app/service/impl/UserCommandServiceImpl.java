package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.event.UserAccessChangedEvent;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户写用例实现。
 *
 * <p>明文口令只在本类停留一次：{@code create} 里立刻 BCrypt，之后整个调用链只有哈希。</p>
 */
@Service
public class UserCommandServiceImpl implements UserCommandService {

    private final UserGateway userGateway;
    private final TenantGateway tenantGateway;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;

    public UserCommandServiceImpl(UserGateway userGateway, TenantGateway tenantGateway,
                                  PasswordEncoder passwordEncoder, ApplicationEventPublisher eventPublisher) {
        this.userGateway = userGateway;
        this.tenantGateway = tenantGateway;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public long create(UserCreateCmd cmd) {
        if (userGateway.existsByUsername(cmd.getUsername())) {
            throw new ServiceException(ErrorCode.CONFLICT, "用户名已存在: " + cmd.getUsername());
        }
        User user = User.create(IdGenerator.nextId(), cmd.getUsername(),
                passwordEncoder.encode(cmd.getPassword()), cmd.getNickname(),
                cmd.getEmail(), cmd.getMobile());
        userGateway.insert(user);
        return user.getId();
    }

    @Override
    @Transactional
    public void update(UserUpdateCmd cmd) {
        User user = require(cmd.getId());
        String previousStatus = user.getStatus();
        user = user.updateProfile(cmd.getNickname(), cmd.getEmail(), cmd.getMobile());
        if (cmd.getStatus() != null) {
            user = user.changeStatus(cmd.getStatus());
        }
        userGateway.update(user);
        if (cmd.getStatus() != null && !cmd.getStatus().equalsIgnoreCase(previousStatus)) {
            eventPublisher.publishEvent(new UserAccessChangedEvent(user.getId()));
        }
    }

    @Override
    @Transactional
    public void resetPassword(long userId, UserPasswordCmd cmd) {
        User user = require(userId).changePassword(passwordEncoder.encode(cmd.getPassword()));
        userGateway.update(user);
    }

    @Override
    @Transactional
    public void bindRoles(long userId, UserRoleCmd cmd) {
        require(userId);
        userGateway.replaceRoles(userId, cmd.getRoleIds());
        // 权限变了：递增租户会话版本，让该租户所有在途令牌失效（设计 2.4 的唯一手段）
        tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
    }

    @Override
    @Transactional
    public void delete(long userId) {
        require(userId);
        userGateway.deleteById(userId);
        eventPublisher.publishEvent(new UserAccessChangedEvent(userId));
    }

    private User require(long userId) {
        return userGateway.findById(userId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
    }
}
