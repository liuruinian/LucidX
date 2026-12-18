package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典项分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class DictPageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    private String typeCode;

    /**
     * 模糊匹配标签或值
     */
    private String keyword;

    /**
     * ACTIVE / DISABLED
     */
    private String status;
}
