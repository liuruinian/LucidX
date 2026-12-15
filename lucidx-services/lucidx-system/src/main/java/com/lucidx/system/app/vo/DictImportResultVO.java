package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV 导入结果。
 */
@Data
public class DictImportResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private int totalRows;

    private int successCount;

    private int updateCount;

    private int failureCount;

    private List<DictImportErrorVO> errors = new ArrayList<>();
}
