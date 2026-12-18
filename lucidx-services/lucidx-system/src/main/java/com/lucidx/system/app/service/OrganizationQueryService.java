package com.lucidx.system.app.service;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.app.dto.PostPageQuery;
import com.lucidx.system.app.vo.DepartmentVO;
import com.lucidx.system.app.vo.OrganizationDirectoryVO;
import com.lucidx.system.app.vo.OrganizationVO;
import com.lucidx.system.app.vo.PostVO;

import java.util.List;

public interface OrganizationQueryService {
    PageResult<OrganizationVO> organizations(OrganizationPageQuery query);

    OrganizationVO organization(long id);

    List<OrganizationVO> organizationOptions();

    List<DepartmentVO> departmentTree(long organizationId);

    DepartmentVO department(long id);

    PageResult<PostVO> posts(PostPageQuery query);

    PostVO post(long id);

    OrganizationDirectoryVO directory();
}
