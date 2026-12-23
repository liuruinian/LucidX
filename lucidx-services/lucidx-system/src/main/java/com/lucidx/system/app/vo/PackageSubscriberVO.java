package com.lucidx.system.app.vo;

/** 绑定企业只显示身份和状态，不提供联系人、域名或企业授权明细。 */
public record PackageSubscriberVO(Long tenantId, String tenantCode, String tenantName, String status) {
}
