package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserAuth;
import com.lucidx.system.infrastructure.dataobject.UserAuthRow;
import com.lucidx.system.infrastructure.dataobject.UserDO;

/**
 * 用户领域对象与数据对象互转。
 */
final class UserConverter {

    private UserConverter() {
    }

    static UserDO toDataObject(User user) {
        UserDO dataObject = new UserDO();
        dataObject.setId(user.getId());
        dataObject.setUsername(user.getUsername());
        dataObject.setPasswordHash(user.getPasswordHash());
        dataObject.setNickname(user.getNickname());
        dataObject.setEmail(user.getEmail());
        dataObject.setMobile(user.getMobile());
        dataObject.setStatus(user.getStatus());
        return dataObject;
    }

    static User toDomain(UserDO dataObject) {
        return User.restore(
                dataObject.getId(),
                dataObject.getUsername(),
                dataObject.getPasswordHash(),
                dataObject.getNickname(),
                dataObject.getEmail(),
                dataObject.getMobile(),
                dataObject.getStatus());
    }

    static UserAuth toAuth(UserAuthRow row) {
        return new UserAuth(row.getUserId(), row.getTenantId(), row.getTenantCode(), row.getUsername(),
                row.getNickname(), row.getPasswordHash(), row.getStatus());
    }
}
