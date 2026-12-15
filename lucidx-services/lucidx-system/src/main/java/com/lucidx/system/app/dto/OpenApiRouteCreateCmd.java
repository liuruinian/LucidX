package com.lucidx.system.app.dto;

import com.lucidx.system.domain.model.value.UpstreamNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建 OpenAPI 路由入参。
 */
@Data
public class OpenApiRouteCreateCmd {

    @NotBlank(message = "路由标识不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9_]{1,63}$",
            message = "路由标识必须是小写字母开头、仅含小写字母/数字/下划线，长度 2~64")
    private String routeKey;

    @NotBlank(message = "路由名称不能为空")
    @Size(max = 128, message = "路由名称不超过 128 字符")
    private String routeName;

    @Size(max = 64, message = "模块不超过 64 字符")
    private String module;

    @NotBlank(message = "HTTP 方法不能为空")
    private String httpMethod;

    @NotBlank(message = "路由路径不能为空")
    @Size(max = 256, message = "路由路径不超过 256 字符")
    private String uri;

    private List<String> hosts;

    @NotEmpty(message = "至少需要一个上游节点")
    private List<UpstreamNode> upstreamNodes;

    @Size(max = 256, message = "上游 Host 不超过 256 字符")
    private String hostHeader;

    private Boolean aclEnabled = Boolean.TRUE;

    @Size(max = 500, message = "备注不超过 500 字符")
    private String remark;
}
