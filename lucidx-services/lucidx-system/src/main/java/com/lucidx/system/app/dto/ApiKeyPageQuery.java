package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * API-Key 分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ApiKeyPageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /**
     * 客户编码/名称/AppKey/联系人模糊匹配
     */
    private String keyword;

    private Integer status;

    private Integer bindStatus;
}
