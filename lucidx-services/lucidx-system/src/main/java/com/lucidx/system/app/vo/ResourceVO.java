package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 资源树节点响应（树与导航共用）。
 */
@Data
public class ResourceVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long parentId;

    /**
     * DIR / MENU / BUTTON / API
     */
    private String resourceType;

    /**
     * P 平台专属 / T 租户可用
     */
    private String scope;

    private String resourceCode;

    private String resourceName;

    private String perms;

    private String routePath;

    private String component;

    private String icon;

    private Integer sortNo;

    private Boolean visible;

    private String httpMethod;

    private String apiPattern;

    private String status;

    /**
     * 子节点；树接口递归填充，导航接口只到 MENU 层
     */
    private List<ResourceVO> children;
}
