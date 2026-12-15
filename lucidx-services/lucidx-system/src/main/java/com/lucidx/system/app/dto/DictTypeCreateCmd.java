package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建字典类型入参。
 */
@Data
public class DictTypeCreateCmd {

    @NotBlank(message = "字典类型编码不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9_]{2,63}$",
            message = "字典类型编码必须是小写字母开头、仅含小写字母/数字/下划线，长度 3~64")
    private String typeCode;

    @NotBlank(message = "字典类型名称不能为空")
    @Size(max = 128, message = "字典类型名称不超过 128 字符")
    private String typeName;

    @Size(max = 255, message = "字典类型说明不超过 255 字符")
    private String description;
}
