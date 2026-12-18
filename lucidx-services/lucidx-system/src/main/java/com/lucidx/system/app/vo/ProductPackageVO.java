package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 产品包列表/详情响应。
 */
@Data
public class ProductPackageVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String packageCode;

    private String packageName;

    private String remark;

    /**
     * 展开后的完整资源闭包
     */
    private List<Long> resourceIds;

    /**
     * DIR + MENU 数量
     */
    private int menuCount;

    /**
     * BUTTON 数量
     */
    private int buttonCount;

    /**
     * API 数量
     */
    private int apiCount;

    /**
     * 闭包资源总数
     */
    private int totalResourceCount;

    /**
     * 绑定该产品包的租户数
     */
    private long tenantCount;
}
