package com.lucidx.system.app.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * CSV 导入行级错误。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DictImportErrorVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private int rowNumber;

    private String message;
}
