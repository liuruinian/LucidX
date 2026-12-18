package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 产品包变更影响预览入参（不落库）。
 */
@Data
public class ProductPackageImpactCmd {

    /**
     * 编辑已有产品包时传入；新建预览可为空
     */
    private Long packageId;

    @NotEmpty(message = "请至少选择一个目录或菜单")
    private List<Long> resourceIds;
}
