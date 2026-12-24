package com.lucidx.system.app.service;

import com.lucidx.common.audit.Audited;
import com.lucidx.system.domain.gateway.FileGateway;
import com.lucidx.system.domain.model.entity.FileObject;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileDownloadTransactionService {
	private final FileGateway files;

	public FileDownloadTransactionService(FileGateway files) {
		this.files = files;
	}

	@Transactional(readOnly = true)
	public FileObject metadata(long id) {
		return this.files.forDownload(id);
	}

	@Transactional
	@Audited(operation = "system:file:download", targetType = "FILE")
	public void completeDownload(long id) {
	}

	@Transactional
	@Audited(operation = "system:file:preview", targetType = "FILE")
	public void completePreview(long id) {
	}
}
