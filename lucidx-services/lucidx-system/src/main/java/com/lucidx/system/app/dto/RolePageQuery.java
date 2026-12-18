package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色分页查询入参（限定在当前租户内）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RolePageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /**
     * 模糊匹配编码或名称
     */
    private String keyword;

    /**
     * ACTIVE / DISABLED
     */
    private String status;
}
