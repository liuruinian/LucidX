package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.UserMembership;
import com.lucidx.system.domain.model.entity.UserMembershipSummary;
import com.lucidx.system.infrastructure.mapper.UserMembershipMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

@Component
public class UserMembershipGatewayImpl implements UserMembershipGateway {
    private final UserMembershipMapper mapper;

    public UserMembershipGatewayImpl(UserMembershipMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public boolean lockUser(long userId) {
        return mapper.lockUser(userId) != null;
    }

    @Override
    public UserMembership find(long userId) {
        return new UserMembership(mapper.primaryDepartment(userId), mapper.departments(userId), mapper.posts(userId));
    }

    @Override
    public void replace(long userId, UserMembership membership) {
        mapper.clearPosts(userId);
        mapper.clearDepartments(userId);
        for (Long departmentId : membership.departmentIds()) {
            mapper.insertDepartment(userId, departmentId, departmentId.equals(membership.primaryDepartmentId()));
        }
        for (Long postId : membership.postIds()) mapper.insertPost(userId, postId);
    }

    @Override
    public Map<Long, UserMembershipSummary> summaries(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) return Map.of();
        Map<Long, UserMembershipMapper.PrimaryRow> primary = new HashMap<>();
        mapper.primarySummaries(userIds).forEach(row -> primary.put(row.userId(), row));
        Map<Long, ArrayList<String>> posts = new HashMap<>();
        mapper.postSummaries(userIds).forEach(row -> posts.computeIfAbsent(row.userId(), ignored -> new ArrayList<>()).add(row.postName()));
        Map<Long, UserMembershipSummary> result = new HashMap<>();
        for (Long userId : userIds) {
            var department = primary.get(userId);
            result.put(userId, new UserMembershipSummary(department == null ? null : department.departmentId(),
                department == null ? null : department.departmentName(), posts.get(userId)));
        }
        return Map.copyOf(result);
    }
}
