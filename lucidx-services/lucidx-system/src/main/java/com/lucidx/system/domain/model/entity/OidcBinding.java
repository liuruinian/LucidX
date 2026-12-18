package com.lucidx.system.domain.model.entity;

import java.time.Instant;

/**
 * 本地用户的企业身份绑定投影：issuer + subject 由受控管理员显式维护。
 */
public record OidcBinding(String issuer, String subject, Instant createdAt) {
}
