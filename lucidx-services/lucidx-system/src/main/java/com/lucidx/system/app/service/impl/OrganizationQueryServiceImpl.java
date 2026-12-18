package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.app.dto.PostPageQuery;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.vo.DepartmentVO;
import com.lucidx.system.app.vo.OrganizationDirectoryVO;
import com.lucidx.system.app.vo.OrganizationVO;
import com.lucidx.system.app.vo.PostVO;
import com.lucidx.system.domain.ability.DepartmentHierarchy;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.PostGateway;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.Post;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class OrganizationQueryServiceImpl implements OrganizationQueryService {
    private final OrganizationGateway organizations;
    private final DepartmentGateway departments;
    private final PostGateway posts;

    public OrganizationQueryServiceImpl(OrganizationGateway organizations, DepartmentGateway departments, PostGateway posts) {
        this.organizations = organizations;
        this.departments = departments;
        this.posts = posts;
    }

    @Override
    public PageResult<OrganizationVO> organizations(OrganizationPageQuery query) {
        var result = organizations.page(query.getKeyword(), query.getStatus(), query.getPageNum(), query.getPageSize());
        return PageResult.of(result.records().stream().map(this::organizationVO).toList(), result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public OrganizationVO organization(long id) {
        return organizationVO(organizations.findById(id).orElseThrow(() -> missing("组织")));
    }

    @Override
    public List<OrganizationVO> organizationOptions() {
        return organizations.listAll().stream().map(this::organizationVO).toList();
    }

    @Override
    public List<DepartmentVO> departmentTree(long organizationId) {
        organization(organizationId);
        List<Department> nodes = departments.listByOrganization(organizationId);
        DepartmentHierarchy.validate(nodes);
        Map<Long, List<Department>> children = nodes.stream().collect(Collectors.groupingBy(Department::parentId));
        return buildTree(0L, children);
    }

    @Override
    public DepartmentVO department(long id) {
        return departmentVO(departments.findById(id).orElseThrow(() -> missing("部门")), List.of());
    }

    @Override
    public PageResult<PostVO> posts(PostPageQuery query) {
        if (query.getOrganizationId() != null) organization(query.getOrganizationId());
        var result = posts.page(query.getOrganizationId(), query.getKeyword(), query.getStatus(), query.getPageNum(), query.getPageSize());
        return PageResult.of(result.records().stream().map(this::postVO).toList(), result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public PostVO post(long id) {
        return postVO(posts.findById(id).orElseThrow(() -> missing("岗位")));
    }

    @Override
    public OrganizationDirectoryVO directory() {
        return new OrganizationDirectoryVO(organizationOptions(), departments.listAll().stream()
            .map(node -> departmentVO(node, List.of())).toList(), posts.listAll().stream().map(this::postVO).toList());
    }

    private List<DepartmentVO> buildTree(Long parentId, Map<Long, List<Department>> children) {
        return children.getOrDefault(parentId, List.of()).stream()
            .map(node -> departmentVO(node, buildTree(node.id(), children))).toList();
    }

    private OrganizationVO organizationVO(Organization value) {
        return new OrganizationVO(value.id(), value.organizationCode(), value.organizationName(), value.sortNo(), value.status());
    }

    private DepartmentVO departmentVO(Department value, List<DepartmentVO> children) {
        return new DepartmentVO(value.id(), value.organizationId(), value.parentId(), value.departmentCode(),
            value.departmentName(), value.sortNo(), value.status(), children);
    }

    private PostVO postVO(Post value) {
        return new PostVO(value.id(), value.organizationId(), value.postCode(), value.postName(), value.sortNo(), value.status());
    }

    private ServiceException missing(String kind) {
        return new ServiceException(ErrorCode.NOT_FOUND, kind + "不存在或不属于当前租户");
    }
}
