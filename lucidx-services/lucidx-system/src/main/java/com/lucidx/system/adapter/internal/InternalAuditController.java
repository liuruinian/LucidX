package com.lucidx.system.adapter.internal;

import java.util.List;

import com.lucidx.api.system.RemoteAuditService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.core.R;
import com.lucidx.system.app.service.AuditService;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/audit")
public class InternalAuditController implements RemoteAuditService {
	private final AuditService service;

	public InternalAuditController(AuditService service) {
		this.service = service;
	}

	@Override
	@PostMapping("/{source}")
	public R<List<String>> ingest(@PathVariable("source") AuditEvent.Source source,
			@RequestBody List<AuditEvent> events) {
		return R.ok(this.service.ingest(source, events));
	}
}
