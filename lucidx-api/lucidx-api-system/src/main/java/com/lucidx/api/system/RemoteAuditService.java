package com.lucidx.api.system;

import java.util.List;

import com.lucidx.api.system.fallback.RemoteAuditServiceFallbackFactory;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.core.R;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 受内部令牌保护，返回 PostgreSQL 已确认事件；BFF 继续用 WebClient 传输，不依赖同步 Feign。
 */
@FeignClient(
	name = SystemApiConstants.SERVICE_NAME,
	contextId = "remoteAuditService",
	path = SystemApiConstants.INTERNAL_PREFIX + "/audit",
	fallbackFactory = RemoteAuditServiceFallbackFactory.class)
public interface RemoteAuditService {
	@PostMapping("/{source}")
	R<List<String>> ingest(@PathVariable("source") AuditEvent.Source source, @RequestBody List<AuditEvent> events);
}
