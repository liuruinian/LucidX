package com.lucidx.api.system.dto;

import com.lucidx.common.core.constant.LxConstants;

/**
 * 用户认证快照：lucidx-auth 校验密码、判断账号状态所需的信息。
 *
 * <p>{@code passwordHash} 是唯一会离开 lucidx-system 的敏感字段，只允许走内部接口，
 * 且 {@link #toString()} 已脱敏，防止整对象被打进日志。</p>
 *
 * @param userId       用户主键，写入 JWT 的 {@code sub}
 * @param tenantId     所属租户
 * @param tenantCode   所属租户编码
 * @param username     登录名
 * @param nickname     昵称，签发令牌时作为展示名
 * @param passwordHash BCrypt 哈希
 * @param status       ACTIVE / DISABLED
 */
public record UserAuthSnapshotDTO(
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
        return "UserAuthSnapshotDTO[userId=" + userId
                + ", tenantCode=" + tenantCode
                + ", username=" + username
                + ", status=" + status
                + ", passwordHash=****]";
    }
}
