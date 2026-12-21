package com.lucidx.system.infrastructure.dataobject;

import java.time.OffsetDateTime;

import lombok.Data;

/**
 * OIDC 绑定只读投影（显式租户过滤，不参与 MyBatis-Plus BaseMapper）。
 */
@Data
public class OidcBindingRow {

	private String issuer;

	private String subject;

	private OffsetDateTime createdAt;
}
