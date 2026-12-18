package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;

/**
 * 用户写用例。
 */
public interface UserCommandService {

    /**
     * 建用户并返回主键；同租户用户名重复抛 {@code ErrorCode.CONFLICT}
     */
    long create(UserCreateCmd cmd);

    /**
     * 改资料与状态（用户名与密码不在其中）
     */
    void update(UserUpdateCmd cmd);

    /**
     * 重置密码：只影响该用户，不递增租户会话版本
     */
    void resetPassword(long userId, UserPasswordCmd cmd);

    /**
     * 覆盖式绑定角色：成功后会递增租户会话版本，让旧令牌失效
     */
    void bindRoles(long userId, UserRoleCmd cmd);

    void delete(long userId);
}
