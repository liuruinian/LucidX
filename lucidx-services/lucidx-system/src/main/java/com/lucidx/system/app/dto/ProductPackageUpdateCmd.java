package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 编辑产品包入参：编码不可修改，资源闭包会同步到所有已绑定租户。
 */
@Data
public class ProductPackageUpdateCmd {

    @NotNull(message = "产品包主键不能为空")
    private Long id;

    @NotBlank(message = "产品包名称不能为空")
    @Size(max = 128, message = "产品包名称不超过 128 字符")
    private String packageName;

    @Size(max = 500, message = "产品包备注不超过 500 字符")
    private String remark;

    @NotEmpty(message = "请至少选择一个目录或菜单")
    private List<Long> resourceIds;
}
