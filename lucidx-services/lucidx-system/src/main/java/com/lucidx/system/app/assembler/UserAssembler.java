package com.lucidx.system.app.assembler;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.system.app.vo.UserVO;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserAuth;

/**
 * 用户领域对象 → 视图对象 / 内部契约 DTO。
 */
public final class UserAssembler {

    private UserAssembler() {
    }

    public static UserVO toVO(User user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setEmail(user.getEmail());
        vo.setMobile(user.getMobile());
        vo.setStatus(user.getStatus());
        return vo;
    }

    /**
     * 认证快照：唯一带出密码哈希的出口，只在内部契约上用。
     */
    public static UserAuthSnapshotDTO toAuthSnapshot(UserAuth userAuth) {
        return new UserAuthSnapshotDTO(
                userAuth.userId(),
                userAuth.tenantId(),
                userAuth.tenantCode(),
                userAuth.username(),
                userAuth.nickname(),
                userAuth.passwordHash(),
                userAuth.status());
    }
}
