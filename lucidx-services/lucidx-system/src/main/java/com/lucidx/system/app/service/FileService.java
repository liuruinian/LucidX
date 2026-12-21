package com.lucidx.system.app.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.Semaphore;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.FileDownload;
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
public class FileService {
	private final SaasAccess access;

	private final FileGateway files;

	private final FileCleanupGateway cleanup;

	private final ObjectStore store;

	// 同时限制解码图片的堆峰值与上传意图所需的嵌套数据库连接。
	private final Semaphore uploads = new Semaphore(2);

	public FileService(SaasAccess access, FileGateway files, FileCleanupGateway cleanup, ObjectStore store) {
		this.access = access;
		this.files = files;
		this.cleanup = cleanup;
		this.store = store;
	}

	@Transactional(readOnly = true)
	public PageResult<FileVO> page(PageQuery query) {
		this.access.require("system:file:list");
		PageResult<FileObject> result = this.files.page(query);
		List<FileVO> output = result.records().stream()
			.map(FileVO::from)
			.toList();
		return PageResult.of(output, result.total(), query);
	}

	@Transactional
	@Audited(operation = "system:file:upload", targetType = "FILE", fromResult = true)
	public FileVO upload(String fileName, String contentType, long size, InputStream source) {
		DataScopePolicy actor = this.access.require("system:file:upload");
		if (!actor.permitsCreation()) {
			throw new ServiceException(ErrorCode.FORBIDDEN);
		}
		if (!this.uploads.tryAcquire()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "上传繁忙，请稍后重试");
		}
		try {
			FileUpload upload = FileUpload.read(fileName, contentType, size, source);
			ObjectKey key = ObjectKey.generate(actor.tenantId());
			FileObject file = new FileObject(IdGenerator.nextId(), key, fileName, contentType, size, upload.sha256());

			this.cleanup.stage(key, actor.userId());
			// 删除意图在外层提交前不可见。上传、元数据或审计失败后数据库回滚会恢复这条清理记录。
			this.cleanup.confirm(key, actor.userId());
			try (InputStream content = upload.open()) {
				this.store.put(key, contentType, size, content);
			}
			this.files.insert(file, actor.userId());
			return FileVO.from(file);
		}
		catch (IOException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "存储写入失败", failure);
		}
		finally {
			this.uploads.release();
		}
	}

	@Transactional
	@Audited(operation = "system:file:download", targetType = "FILE")
	public FileDownload download(long id) {
		this.access.require("system:file:download");
		FileObject file = this.files.forDownload(id);
		if (file.byteSize() < 1 || file.byteSize() > FileUpload.MAX_BYTES) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件元数据无效");
		}

		try (InputStream source = this.store.open(file.objectKey())) {
			byte[] bytes = source.readNBytes((int) file.byteSize() + 1);
			if (bytes.length != file.byteSize() || !file.sha256().equals(FileUpload.sha256(bytes))) {
				throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件完整性检查失败");
			}
			return new FileDownload(FileVO.from(file), bytes);
		}
		catch (IOException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "存储读取失败", failure);
		}
	}

	@Transactional
	@Audited(operation = "system:file:delete", targetType = "FILE")
	public void delete(long id) {
		DataScopePolicy actor = this.access.require("system:file:delete");
		FileObject file = this.files.delete(id);
		this.cleanup.scheduleRemoval(file.objectKey(), actor.userId());
	}
}
