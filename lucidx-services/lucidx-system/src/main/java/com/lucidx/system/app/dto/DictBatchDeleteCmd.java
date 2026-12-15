package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量删除字典项入参。
 */
@Data
public class DictBatchDeleteCmd {

    @NotEmpty(message = "字典项主键不能为空")
    @Size(max = 500, message = "单次最多处理 500 条")
    private List<Long> ids;
}
