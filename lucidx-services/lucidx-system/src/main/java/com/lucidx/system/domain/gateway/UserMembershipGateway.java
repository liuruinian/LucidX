package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.entity.UserMembership;
import com.lucidx.system.domain.model.entity.UserMembershipSummary;

import java.util.Collection;
import java.util.Map;

/**
 * 所有主体查询和锁定都在当前租户过滤内执行。
 */
public interface UserMembershipGateway {
    boolean lockUser(long userId);

    UserMembership find(long userId);

    void replace(long userId, UserMembership membership);

    Map<Long, UserMembershipSummary> summaries(Collection<Long> userIds);
}
