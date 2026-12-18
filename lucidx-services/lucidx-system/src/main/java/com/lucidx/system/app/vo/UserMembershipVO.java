package com.lucidx.system.app.vo;

import java.util.List;

public record UserMembershipVO(Long primaryDepartmentId, List<Long> departmentIds, List<Long> postIds) {
    public UserMembershipVO {
        departmentIds = List.copyOf(departmentIds);
        postIds = List.copyOf(postIds);
    }
}
