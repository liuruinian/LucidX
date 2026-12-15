package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.RoleAssembler;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.vo.RoleVO;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 角色读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class RoleQueryServiceImpl implements RoleQueryService {

    private final RoleGateway roleGateway;

    public RoleQueryServiceImpl(RoleGateway roleGateway) {
        this.roleGateway = roleGateway;
    }

    @Override
    public PageResult<RoleVO> page(RolePageQuery query) {
        PageResult<Role> result = roleGateway.page(query.getKeyword(), query.getStatus(),
                query.getPageNum(), query.getPageSize());
        return PageResult.of(result.records().stream().map(RoleAssembler::toVO).toList(),
                result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public RoleVO detail(long roleId) {
        RoleVO vo = RoleAssembler.toVO(require(roleId));
        vo.setResourceIds(List.copyOf(roleGateway.findResourceIds(roleId)));
        return vo;
    }

    @Override
    public Set<Long> resourceIds(long roleId) {
        require(roleId);
        return roleGateway.findResourceIds(roleId);
    }

    private Role require(long roleId) {
        return roleGateway.findById(roleId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "角色不存在: " + roleId));
    }
}
