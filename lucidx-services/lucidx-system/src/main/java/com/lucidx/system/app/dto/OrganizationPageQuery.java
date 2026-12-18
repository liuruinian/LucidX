package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OrganizationPageQuery extends PageQuery {
    private static final long serialVersionUID = 1L;
    private String keyword;
    private String status;
}
