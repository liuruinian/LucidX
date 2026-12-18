package com.lucidx.system.app.vo;

import java.time.Instant;

/**
 * 企业身份绑定展示：只返回显式绑定的 issuer、subject 与绑定时间。
 */
public record OidcBindingVO(String issuer, String subject, Instant createdAt) {
}
