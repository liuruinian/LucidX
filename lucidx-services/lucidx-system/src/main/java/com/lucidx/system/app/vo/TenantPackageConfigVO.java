package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 租户当前产品包与权限池配置。
 */
@Data
public class TenantPackageConfigVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long tenantId;

    private String tenantCode;

    private String tenantName;

    private String tenantType;

    private Long packageId;

    private String packageName;

    /**
     * 当前产品包来源的权限池资源
     */
    private List<Long> packageResourceIds;

    /**
     * 当前手工补充的权限池资源
     */
    private List<Long> manualResourceIds;

    /**
     * 有效权限池（PACKAGE ∪ MANUAL）
     */
    private List<Long> effectiveResourceIds;
}
