package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量启停字典项入参。
 */
@Data
public class DictBatchStatusCmd {

    @NotEmpty(message = "字典项主键不能为空")
    @Size(max = 500, message = "单次最多处理 500 条")
    private List<Long> ids;

    @Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
    private String status;
}
