package com.lucidx.system.app.dto;

import lombok.Data;

/**
 * 同步 API 路由入参。
 */
@Data
public class OpenApiRouteSyncCmd {

    /**
     * 必须显式确认已知晓启用 ACL 后未授权 AppKey 将被拒绝
     */
    private boolean confirmAcl;

    /**
     * 是否清理表外但带 lucidx-managed 标签的路由
     */
    private boolean cleanup;
}
