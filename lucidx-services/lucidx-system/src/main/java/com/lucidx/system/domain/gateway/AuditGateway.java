package com.lucidx.system.domain.gateway;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.AuditArchiveEntry;
import com.lucidx.system.domain.model.entity.AuditArchiveHead;
import com.lucidx.system.domain.model.entity.AuditRecord;
import com.lucidx.system.domain.model.entity.AuditSearch;

public interface AuditGateway {
	int RETENTION_BATCH = 1000;

	void appendOutbox(AuditEvent event);

	int collect(int limit);

	Backlog backlog();

	record Backlog(long pending, long dead) {
	}

	boolean aggregate(AuditEvent event);

	int aggregateBatch(List<AuditEvent> events);

	/** 按时间和事件 ID 降序，额外返回一条用于判断是否仍有后续记录。 */
	List<AuditRecord> window(AuditSearch search, String cursor);

	PageResult<AuditRecord> page(AuditSearch search);

	Optional<AuditRecord> find(String eventId);

	int purgeBefore(Instant cutoff);

	int archivePending(int limit);

	List<AuditArchiveEntry> archiveWindow(String chainId, long fromSequence, long toSequence);

	Optional<AuditArchiveEntry> archivePoint(String chainId, long sequence);

	List<AuditArchiveHead> archiveHeads();
}
