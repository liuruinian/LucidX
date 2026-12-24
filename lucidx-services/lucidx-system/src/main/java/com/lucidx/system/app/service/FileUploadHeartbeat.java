package com.lucidx.system.app.service;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;

import com.lucidx.common.storage.ObjectKey;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileUploadHeartbeat {
	private static final Logger log = LoggerFactory.getLogger(FileUploadHeartbeat.class);

	private final FileCleanupGateway cleanup;

	private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread worker = new Thread(task, "file-upload-heartbeat");
		worker.setDaemon(true);
		return worker;
	});

	public FileUploadHeartbeat(FileCleanupGateway cleanup) {
		this.cleanup = cleanup;
	}

	public Lease start(ObjectKey key, long actor) {
		ScheduledFuture<?> future = this.executor.scheduleAtFixedRate(() -> heartbeat(key, actor),
				30, 30, TimeUnit.SECONDS);
		return () -> future.cancel(false);
	}

	private void heartbeat(ObjectKey key, long actor) {
		try {
			if (!this.cleanup.heartbeat(key, actor)) {
				log.warn("FILE_UPLOAD_LEASE_LOST tenantId={}", key.tenantId());
			}
		}
		catch (RuntimeException failure) {
			log.error("FILE_UPLOAD_HEARTBEAT_FAILED tenantId={} errorType={}", key.tenantId(),
					failure.getClass().getSimpleName());
		}
	}

	@PreDestroy
	void shutdown() {
		this.executor.shutdownNow();
	}

	public interface Lease extends AutoCloseable {
		@Override
		void close();
	}
}
