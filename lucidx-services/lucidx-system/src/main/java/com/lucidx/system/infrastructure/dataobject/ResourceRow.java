package com.lucidx.system.infrastructure.dataobject;

import lombok.Data;

/**
 * 资源树只读投影（{@code lx_sys_resource} 的最小列）。
 */
@Data
public class ResourceRow {

    private Long id;

    private Long parentId;

    private String resourceType;

    private String status;
}
