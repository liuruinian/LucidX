package com.lucidx.system.domain.model.entity;

import java.util.List;

/**
 * 用户分页批量取得的归属摘要，避免逐行查询。
 */
public record UserMembershipSummary(Long primaryDepartmentId, String primaryDepartmentName, List<String> postNames) {
    public UserMembershipSummary {
        postNames = postNames == null ? List.of() : List.copyOf(postNames);
    }

    public static UserMembershipSummary empty() {
        return new UserMembershipSummary(null, null, List.of());
    }
}
