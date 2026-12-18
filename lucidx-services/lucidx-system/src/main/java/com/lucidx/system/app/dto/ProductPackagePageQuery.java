package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 产品包分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ProductPackagePageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    /**
     * 模糊匹配编码或名称
     */
    private String keyword;
}
