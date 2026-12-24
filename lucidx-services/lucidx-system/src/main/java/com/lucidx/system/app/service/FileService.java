package com.lucidx.system.app.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.Semaphore;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.dto.FilePageQuery;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.FileDownload;
import com.lucidx.system.app.vo.FilePreview;
import com.lucidx.system.app.vo.FileVO;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import com.lucidx.system.domain.gateway.FileGateway;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.domain.model.entity.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileService {
	private static final Logger log = LoggerFactory.getLogger(FileService.class);

	private final SaasAccess access;

	private final FileGateway files;

	private final FileCleanupGateway cleanup;

	private final ObjectStore store;

	private final FileUploadTransactionService uploadTransactions;

	private final FileDownloadTransactionService downloadTransactions;

	private final FileUploadHeartbeat uploadHeartbeat;

	private final FileAuditFailureService auditFailures;

	// 同时限制解码图片的堆峰值与上传意图所需的嵌套数据库连接。
	private final Semaphore uploads = new Semaphore(2);

	public FileService(SaasAccess access, FileGateway files, FileCleanupGateway cleanup, ObjectStore store,
			FileUploadTransactionService uploadTransactions, FileDownloadTransactionService downloadTransactions,
			FileUploadHeartbeat uploadHeartbeat, FileAuditFailureService auditFailures) {
		this.access = access;
		this.files = files;
		this.cleanup = cleanup;
		this.store = store;
		this.uploadTransactions = uploadTransactions;
		this.downloadTransactions = downloadTransactions;
		this.uploadHeartbeat = uploadHeartbeat;
		this.auditFailures = auditFailures;
	}

	@Transactional(readOnly = true)
	public PageResult<FileVO> page(PageQuery query) {
		return page(query, null, null);
	}

	@Transactional(readOnly = true)
	public PageResult<FileVO> page(FilePageQuery query) {
		return page((PageQuery) query, trimToNull(query.getKeyword()), trimToNull(query.getMediaType()));
	}

	private PageResult<FileVO> page(PageQuery query, String keyword, String mediaType) {
		this.access.require("system:file:list");
		PageResult<FileObject> result = this.files.page(query, keyword, mediaType);
		List<FileVO> output = result.records().stream()
			.map(FileVO::from)
			.toList();
		return PageResult.of(output, result.total(), query);
	}

	@Transactional(readOnly = true)
	public FileVO detail(long id) {
		this.access.require("system:file:list");
		return FileVO.from(this.files.detail(id));
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public FileVO upload(String fileName, String contentType, long size, InputStream source) {
		boolean acquired = false;
		boolean staged = false;
		boolean transactionAttempted = false;
		ObjectKey key = null;
		long actor = 0;
		try {
			DataScopePolicy policy = this.access.require("system:file:upload");
			if (!policy.permitsCreation()) {
				throw new ServiceException(ErrorCode.FORBIDDEN);
			}
			if (!this.uploads.tryAcquire()) {
				throw new ServiceException(ErrorCode.OPERATION_REJECTED, "上传繁忙，请稍后重试");
			}
			acquired = true;
			actor = policy.userId();
			FileUpload upload = FileUpload.read(fileName, contentType, size, source);
			key = ObjectKey.generate(policy.tenantId());

			this.cleanup.stage(key, actor);
			staged = true;
			try (FileUploadHeartbeat.Lease lease = this.uploadHeartbeat.start(key, actor);
					InputStream content = upload.open()) {
				this.store.put(key, contentType, size, content);
			}
			transactionAttempted = true;
			return this.uploadTransactions.recordUpload(upload, key, actor);
		}
		catch (IOException failure) {
			ServiceException error = new ServiceException(ErrorCode.SYSTEM_ERROR, "存储写入失败", failure);
			auditFailure(error, "upload", transactionAttempted, () -> this.auditFailures.upload(error));
			compensate(key, actor, staged, error);
			throw error;
		}
		catch (RuntimeException failure) {
			auditFailure(failure, "upload", transactionAttempted, () -> this.auditFailures.upload(failure));
			compensate(key, actor, staged, failure);
			throw failure;
		}
		finally {
			if (acquired) {
				this.uploads.release();
			}
		}
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public FileDownload download(long id) {
		boolean completionAttempted = false;
		try {
			this.access.require("system:file:download");
			FileObject file = this.downloadTransactions.metadata(id);
			if (file.byteSize() < 1 || file.byteSize() > FileUpload.MAX_BYTES) {
				throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件元数据无效");
			}

			try (InputStream source = this.store.open(file.objectKey())) {
				byte[] bytes = source.readNBytes((int) file.byteSize() + 1);
				if (bytes.length != file.byteSize() || !file.sha256().equals(FileUpload.sha256(bytes))) {
					throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件完整性检查失败");
				}
				completionAttempted = true;
				this.downloadTransactions.completeDownload(id);
				return new FileDownload(FileVO.from(file), bytes);
			}
		}
		catch (IOException failure) {
			ServiceException error = new ServiceException(ErrorCode.SYSTEM_ERROR, "存储读取失败", failure);
			auditFailure(error, "download", completionAttempted, () -> this.auditFailures.download(id, error));
			throw error;
		}
		catch (RuntimeException failure) {
			auditFailure(failure, "download", completionAttempted, () -> this.auditFailures.download(id, failure));
			throw failure;
		}
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public FilePreview preview(long id) {
		boolean completionAttempted = false;
		try {
			this.access.require("system:file:download");
			FileObject file = this.downloadTransactions.metadata(id);
			if (file.byteSize() < 1 || file.byteSize() > FileUpload.MAX_BYTES) {
				throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件元数据无效");
			}
			if (!"text/plain".equals(file.mediaType()) && !"image/png".equals(file.mediaType())
					&& !"image/jpeg".equals(file.mediaType())) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "文件类型不支持预览");
			}

			try (InputStream source = this.store.open(file.objectKey())) {
				byte[] bytes = source.readNBytes((int) file.byteSize() + 1);
				if (bytes.length != file.byteSize() || !file.sha256().equals(FileUpload.sha256(bytes))) {
					throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件完整性检查失败");
				}
				FileUpload.validatePreview(bytes, file.mediaType());
				completionAttempted = true;
				this.downloadTransactions.completePreview(id);
				return new FilePreview(FileVO.from(file), bytes);
			}
		}
		catch (IOException failure) {
			ServiceException error = new ServiceException(ErrorCode.SYSTEM_ERROR, "存储读取失败", failure);
			auditFailure(error, "preview", completionAttempted, () -> this.auditFailures.preview(id, error));
			throw error;
		}
		catch (RuntimeException failure) {
			auditFailure(failure, "preview", completionAttempted, () -> this.auditFailures.preview(id, failure));
			throw failure;
		}
	}

	@Transactional
	@Audited(operation = "system:file:delete", targetType = "FILE")
	public void delete(long id) {
		DataScopePolicy actor = this.access.require("system:file:delete");
		FileObject file = this.files.delete(id);
		this.cleanup.scheduleRemoval(file.objectKey(), actor.userId());
	}

	private void auditFailure(RuntimeException failure, String operation, boolean attempted, Runnable audit) {
		if (attempted) {
			return;
		}
		try {
			audit.run();
		}
		catch (RuntimeException auditError) {
			failure.addSuppressed(auditError);
			log.error("FILE_FAILURE_AUDIT_FAILED operation={} errorType={}", operation,
					auditError.getClass().getSimpleName());
		}
	}

	private void compensate(ObjectKey key, long actor, boolean staged, RuntimeException failure) {
		if (!staged || key == null) {
			return;
		}
		try {
			this.cleanup.compensate(key, actor);
		}
		catch (RuntimeException cleanupError) {
			failure.addSuppressed(cleanupError);
			log.error("FILE_CLEANUP_COMPENSATION_FAILED tenantId={} errorType={}", key.tenantId(),
					cleanupError.getClass().getSimpleName());
		}
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
