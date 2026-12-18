package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建 API-Key 入参。
 */
@Data
public class ApiKeyCreateCmd {

    @NotBlank(message = "客户编码不能为空")
    @Pattern(regexp = "^[A-Za-z0-9._-]{1,64}$", message = "客户编码必须是 1~64 位字母、数字或 . _ -")
    private String customerCode;

    @NotBlank(message = "客户名称不能为空")
    @Size(max = 128, message = "客户名称不超过 128 字符")
    private String customerName;

    @Size(max = 32, message = "客户类型不超过 32 字符")
    private String customerType;

    @Size(max = 64, message = "联系人不超过 64 字符")
    private String contactPerson;

    @Size(max = 32, message = "联系电话不超过 32 字符")
    private String contactPhone;

    @Email(message = "联系邮箱格式不正确")
    @Size(max = 128, message = "联系邮箱不超过 128 字符")
    private String contactEmail;

    @Size(max = 64, message = "所属区域不超过 64 字符")
    private String region;

    @Size(max = 500, message = "备注不超过 500 字符")
    private String remark;

    /**
     * 可选 JSON 对象字符串，最多 8192 字节
     */
    private String extJson;
}
