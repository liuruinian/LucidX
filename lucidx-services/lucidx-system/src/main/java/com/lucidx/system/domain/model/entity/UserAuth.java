package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.constant.LxConstants;

/**
 * 认证投影：只含登录链路需要的字段（含密码哈希）。
 *
 * <p>为什么单独一个类型而不是复用 {@link User}：认证查询要跨租户（按企业编码定位用户），
 * 也不该把昵称邮箱等资料带出去。单独投影让"哪些字段会离开本服务"显式可见。</p>
 */
public record UserAuth(
        Long userId,
        Long tenantId,
        String tenantCode,
        String username,
        String nickname,
        String passwordHash,
        String status
) {

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equalsIgnoreCase(status);
    }

    @Override
    public String toString() {
        return "UserAuth[userId=" + userId + ", tenantCode=" + tenantCode
                + ", username=" + username + ", status=" + status + ", passwordHash=****]";
    }
}
