package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建产品包入参：勾选目录/菜单节点，服务端写时展开完整资源闭包。
 */
@Data
public class ProductPackageCreateCmd {

    @NotBlank(message = "产品包编码不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9_-]{1,63}$",
            message = "产品包编码必须是小写字母开头、仅含小写字母/数字/下划线/中划线，长度 2~64")
    private String packageCode;

    @NotBlank(message = "产品包名称不能为空")
    @Size(max = 128, message = "产品包名称不超过 128 字符")
    private String packageName;

    @Size(max = 500, message = "产品包备注不超过 500 字符")
    private String remark;

    @NotEmpty(message = "请至少选择一个目录或菜单")
    private List<Long> resourceIds;
}
