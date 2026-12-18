package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页查询入参（始终限定在当前租户内）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserPageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /**
     * 模糊匹配用户名或昵称
     */
    private String keyword;

    /**
     * ACTIVE / DISABLED
     */
    private String status;
}
