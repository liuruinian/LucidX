package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 产品包下拉选项。
 */
@Data
public class ProductPackageOptionVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String packageCode;

    private String packageName;
}
