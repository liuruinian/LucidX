package com.lucidx.system.infrastructure.dataobject;

import lombok.Data;

/**
 * 认证查询投影（含 {@code tenant_id} 与 {@code tenant_code}）。
 *
 * <p>为什么不直接用 {@link UserDO}：它不声明 {@code tenantId}（避免拦截器误判），
 * 而登录链路必须拿到租户主键与编码。投影只承载这条 SQL 的列，不参与任何写入。</p>
 */
@Data
public class UserAuthRow {

    private Long userId;

    private Long tenantId;

    private String tenantCode;

    private String username;

    private String nickname;

    private String passwordHash;

    private String status;
}
