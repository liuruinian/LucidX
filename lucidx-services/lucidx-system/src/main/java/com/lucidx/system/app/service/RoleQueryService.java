package com.lucidx.system.app.service;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.vo.RoleVO;

import java.util.Set;

/**
 * 角色读用例。
 */
public interface RoleQueryService {

    PageResult<RoleVO> page(RolePageQuery query);

    /**
     * 详情带已授权资源 ID 集合
     */
    RoleVO detail(long roleId);

    /**
     * 已授权资源 ID（供差集与前端树回显）
     */
    Set<Long> resourceIds(long roleId);
}
