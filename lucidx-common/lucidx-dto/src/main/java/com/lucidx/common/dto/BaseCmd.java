package com.lucidx.common.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 通用写操作入参基类：新建时 {@code id} 为空，更新时必填。
 *
 * <p>不用 {@code Long id} 做校验分组的原因是：Controller 侧的校验分组已经区分了 Create/Update，
 * 这里保留 id 只是为了 Update 场景少写一个字段。</p>
 */
@Data
public class BaseCmd implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 更新时必填；新建时必须为空，防止前端指定主键越权写入
     */
    private Long id;
}
