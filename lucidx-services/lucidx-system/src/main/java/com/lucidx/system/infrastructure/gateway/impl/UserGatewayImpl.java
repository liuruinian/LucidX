package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserAuth;
import com.lucidx.system.infrastructure.dataobject.UserAuthRow;
import com.lucidx.system.infrastructure.dataobject.UserDO;
import com.lucidx.system.infrastructure.mapper.UserMapper;
import com.lucidx.system.infrastructure.mapper.UserRoleMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * 用户持久化适配器。
 *
 * <p>关系表（{@code lx_sys_user_role}）没有租户列，因此所有绑定操作都先 {@link #findById} 一次：
 * 这条查询会被租户拦截器过滤，查不到说明"不是你家的用户"，直接拒绝。
 * 少了这一步，知道 userId 就能改别家的角色绑定。</p>
 */
@Component
public class UserGatewayImpl implements UserGateway {

    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final com.lucidx.system.infrastructure.mapper.OidcBindingMapper oidcBindingMapper;

    public UserGatewayImpl(UserMapper userMapper, UserRoleMapper userRoleMapper,
                           com.lucidx.system.infrastructure.mapper.OidcBindingMapper oidcBindingMapper) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.oidcBindingMapper = oidcBindingMapper;
    }

    @Override
    public Optional<User> findById(long userId) {
        return Optional.ofNullable(userMapper.selectById(userId)).map(UserConverter::toDomain);
    }

    @Override
    public Optional<User> findByIdAndTenant(long userId, long tenantId) {
        return Optional.ofNullable(userMapper.selectByIdAndTenant(userId, tenantId))
            .map(UserConverter::toDomain);
    }

    @Override
    public Optional<User> findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectOne(Wrappers.<UserDO>lambdaQuery()
            .eq(UserDO::getUsername, username)
            .last("limit 1"))).map(UserConverter::toDomain);
    }

    @Override
    public boolean existsByUsername(String username) {
        return userMapper.exists(Wrappers.<UserDO>lambdaQuery().eq(UserDO::getUsername, username));
    }

    @Override
    public PageResult<User> page(String keyword, String status, int pageNum, int pageSize) {
        Page<UserDO> page = userMapper.selectPage(new Page<>(pageNum, pageSize),
            Wrappers.<UserDO>lambdaQuery()
                // 大小写不敏感搜索：{0} 是参数占位符，不拼接字符串
                .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                    .apply("lower(username) like lower({0})", "%" + keyword + "%")
                    .or()
                    .apply("lower(nickname) like lower({0})", "%" + keyword + "%"))
                .eq(status != null && !status.isBlank(), UserDO::getStatus, status)
                .orderByDesc(UserDO::getCreatedAt));
        List<User> records = page.getRecords().stream().map(UserConverter::toDomain).toList();
        return PageResult.of(records, page.getTotal(), pageNum, pageSize);
    }

    @Override
    public void insert(User user) {
        try {
            userMapper.insert(UserConverter.toDataObject(user));
        } catch (DuplicateKeyException e) {
            // 唯一索引是 (tenant_id, username) 的部分索引：同租户重名被拒，跨租户可同名
            throw new ServiceException(ErrorCode.CONFLICT, "用户名已存在: " + user.getUsername());
        }
    }

    @Override
    public void update(User user) {
        UserDO patch = new UserDO();
        int rows = userMapper.update(patch, Wrappers.<UserDO>lambdaUpdate()
            .eq(UserDO::getId, user.getId())
            .set(UserDO::getNickname, user.getNickname())
            .set(UserDO::getEmail, user.getEmail())
            .set(UserDO::getMobile, user.getMobile())
            .set(UserDO::getStatus, user.getStatus())
            .set(UserDO::getPasswordHash, user.getPasswordHash()));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + user.getId());
        }
    }

    @Override
    @Transactional
    public void deleteById(long userId) {
        int rows = userMapper.deleteById(userId);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
        }
        userRoleMapper.deleteByUserId(userId);
        oidcBindingMapper.deleteByUser(com.lucidx.common.tenant.TenantContextHolder.require().tenantId(), userId);
    }

    @Override
    public Optional<UserAuth> findAuthByTenantCode(String tenantCode, String username) {
        if (tenantCode == null || tenantCode.isBlank() || username == null || username.isBlank()) {
            return Optional.empty();
        }
        UserAuthRow row = userMapper.selectAuthByTenantCode(tenantCode, username);
        return Optional.ofNullable(row).map(UserConverter::toAuth);
    }

    @Override
    public Optional<UserAuth> findAuthById(long userId) {
        return Optional.ofNullable(userMapper.selectAuthById(userId)).map(UserConverter::toAuth);
    }

    @Override
    public List<Long> findRoleIds(long userId) {
        requireVisibleUser(userId);
        return userRoleMapper.selectRoleIds(userId);
    }

    @Override
    @Transactional
    public void replaceRoles(long userId, List<Long> roleIds) {
        // 先确认这个用户属于当前租户，再动关系表——关系表本身没有租户列
        requireVisibleUser(userId);
        userRoleMapper.deleteByUserId(userId);
        if (roleIds == null) {
            return;
        }
        roleIds.stream().distinct().forEach(roleId -> userRoleMapper.insertIgnore(userId, roleId));
    }

    private void requireVisibleUser(long userId) {
        if (findById(userId).isEmpty()) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "用户不存在或不属于当前租户: " + userId);
        }
    }
}
