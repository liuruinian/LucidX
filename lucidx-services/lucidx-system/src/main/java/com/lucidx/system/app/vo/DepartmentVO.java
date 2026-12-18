package com.lucidx.system.app.vo;

import java.util.List;

public record DepartmentVO(Long id, Long organizationId, Long parentId, String departmentCode,
                           String departmentName, Integer sortNo, String status, List<DepartmentVO> children) {
    public DepartmentVO {
        children = children == null ? List.of() : List.copyOf(children);
    }
}
