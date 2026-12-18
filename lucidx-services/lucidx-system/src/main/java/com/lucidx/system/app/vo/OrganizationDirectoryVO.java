package com.lucidx.system.app.vo;

import java.util.List;

/**
 * 用户归属选择所需目录，包含停用项以便展示和清理已有绑定。
 */
public record OrganizationDirectoryVO(List<OrganizationVO> organizations,
                                      List<DepartmentVO> departments, List<PostVO> posts) {
    public OrganizationDirectoryVO {
        organizations = List.copyOf(organizations);
        departments = List.copyOf(departments);
        posts = List.copyOf(posts);
    }
}
