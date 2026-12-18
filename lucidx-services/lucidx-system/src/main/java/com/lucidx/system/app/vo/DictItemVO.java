package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 字典项响应。
 */
@Data
public class DictItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String typeCode;

    private String label;

    private String value;

    private Integer sortNo;

    private String status;

    private String remark;

    /**
     * 所属类型是否为系统内置类型；前端据此禁用值编辑与删除
     */
    private Boolean systemFlag;
}
