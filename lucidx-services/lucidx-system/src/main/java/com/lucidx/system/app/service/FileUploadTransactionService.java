package com.lucidx.system.app.service;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.system.app.vo.FileVO;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import com.lucidx.system.domain.gateway.FileGateway;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.domain.model.entity.FileUpload;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileUploadTransactionService {
	private final FileGateway files;

	private final FileCleanupGateway cleanup;

	public FileUploadTransactionService(FileGateway files, FileCleanupGateway cleanup) {
		this.files = files;
		this.cleanup = cleanup;
	}

	@Transactional
	@Audited(operation = "system:file:upload", targetType = "FILE", fromResult = true)
	public FileVO recordUpload(FileUpload upload, ObjectKey key, long actor) {
		FileObject file = new FileObject(IdGenerator.nextId(), key, upload.fileName(), upload.mediaType(),
				upload.size(), upload.sha256());
		this.cleanup.confirm(key, actor);
		this.files.insert(file, actor);
		return FileVO.from(file);
	}
}
