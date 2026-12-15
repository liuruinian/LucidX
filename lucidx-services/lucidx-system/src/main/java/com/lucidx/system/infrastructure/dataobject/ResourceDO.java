package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 资源树表数据对象（{@code lx_sys_resource}）。
 *
 * <p>全局表，不含 {@code tenantId}；也不含审计列——V1 建表时资源树就没有
 * {@code created_by/at}，且资源种子由 Flyway 写入（无登录上下文，审计列恒为空，没有意义）。</p>
 */
@Data
@TableName("lx_sys_resource")
public class ResourceDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private Long parentId;

    private String resourceType;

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

    @TableLogic(value = "0", delval = "1")
    private String delFlag;
}
