package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建资源节点入参。
 */
@Data
public class ResourceCreateCmd {

    /**
     * 父节点，根节点传 0
     */
    @NotNull(message = "parentId 不能为空，根节点传 0")
    private Long parentId;

    @NotBlank(message = "资源类型不能为空")
    @Pattern(regexp = "DIR|MENU|BUTTON|API", message = "资源类型只能是 DIR / MENU / BUTTON / API")
    private String resourceType;

    @NotBlank(message = "资源范围不能为空")
    @Pattern(regexp = "P|T", message = "资源范围只能是 P（平台专属）或 T（租户可用）")
    private String scope;

    @NotBlank(message = "资源编码不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9:_-]{1,127}$",
        message = "资源编码必须是小写字母开头、仅含小写字母/数字/冒号/下划线/中划线，长度 2~128")
    private String resourceCode;

    @NotBlank(message = "资源名称不能为空")
    @Size(max = 128, message = "资源名称不超过 128 字符")
    private String resourceName;

    /**
     * 按钮与接口共用同一个权限标识
     */
    @Size(max = 128, message = "权限标识不超过 128 字符")
    private String perms;

    private String routePath;

    private String component;

    private String icon;

    private Integer sortNo;

    private Boolean visible;

    /**
     * API 资源必填
     */
    private String httpMethod;

    /**
     * API 资源必填，如 GET /system/user/{id}
     */
    private String apiPattern;
}
