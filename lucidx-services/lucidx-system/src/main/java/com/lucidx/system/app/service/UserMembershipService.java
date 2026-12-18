package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.vo.UserMembershipVO;

public interface UserMembershipService {
    UserMembershipVO detail(long userId);

    void replace(long userId, UserMembershipCmd cmd);
}
