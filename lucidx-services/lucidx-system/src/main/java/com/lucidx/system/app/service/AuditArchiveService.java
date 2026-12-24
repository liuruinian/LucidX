package com.lucidx.system.app.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.ProtectedCsv;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.vo.AuditArchiveVerificationVO;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.system.domain.model.entity.AuditArchiveEntry;
import com.lucidx.system.domain.model.entity.AuditArchiveHead;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;

/** 审计哈希链验证、导出和受控历史回填。 */
@Service
public class AuditArchiveService {

	private static final String GENESIS_HASH = "0".repeat(64);

	private static final int MAX_VERIFY_RANGE = 10_000;

	private static final int MAX_EXPORT_ROWS = 1_000;

	private final AuditGateway gateway;

	public AuditArchiveService(AuditGateway gateway) {
		this.gateway = gateway;
	}

	public int archivePending(int limit) {
		if (limit < 1 || limit > 200) {
			throw new IllegalArgumentException("审计归档批次必须为 1 至 200");
		}
		return this.gateway.archivePending(limit);
	}

	public AuditArchiveVerificationVO verifyChain(@Nullable Long tenantId, long fromSequence, long toSequence) {
		String chainId = chainId(tenantId);
		validateRange(fromSequence, toSequence, MAX_VERIFY_RANGE);
		String previousHash = GENESIS_HASH;
		if (fromSequence > 1) {
			AuditArchiveEntry anchor = this.gateway.archivePoint(chainId, fromSequence - 1).orElse(null);
			if (anchor == null) {
				return invalidResult(chainId, fromSequence, toSequence, 0, "MISSING_ANCHOR");
			}
			String anchorFailure = validateEntry(anchor, chainId);
			if (anchorFailure != null) {
				String reason = "ENTRY_HASH_MISMATCH".equals(anchorFailure) ? "ANCHOR_HASH_MISMATCH"
					: anchorFailure;
				return invalidResult(chainId, fromSequence, toSequence, 0, reason);
			}
			if (anchor.sequence() > 1) {
				AuditArchiveEntry beforeAnchor = this.gateway.archivePoint(chainId, anchor.sequence() - 1)
					.orElse(null);
				if (beforeAnchor == null || !anchor.previousHash().equals(beforeAnchor.entryHash())) {
					return invalidResult(chainId, fromSequence, toSequence, 0,
						"ANCHOR_PREVIOUS_HASH_MISMATCH");
				}
			}
			previousHash = anchor.entryHash();
		}
		List<AuditArchiveEntry> entries = this.gateway.archiveWindow(chainId, fromSequence, toSequence);
		long expectedSequence = fromSequence;
		long checked = 0;
		for (AuditArchiveEntry entry : entries) {
			if (entry.sequence() != expectedSequence) {
				return invalidResult(chainId, fromSequence, toSequence, checked, "SEQUENCE_GAP");
			}
			if (!previousHash.equals(entry.previousHash())) {
				return invalidResult(chainId, fromSequence, toSequence, checked, "PREVIOUS_HASH_MISMATCH");
			}
			String identityFailure = validateEntry(entry, chainId);
			if (identityFailure != null) {
				return invalidResult(chainId, fromSequence, toSequence, checked, identityFailure);
			}
			String expectedHash = AuditJson.hash(previousHash + "\n" + entry.sequence() + "\n"
				+ entry.eventJson());
			if (!expectedHash.equals(entry.entryHash())) {
				return invalidResult(chainId, fromSequence, toSequence, checked, "ENTRY_HASH_MISMATCH");
			}
			previousHash = entry.entryHash();
			expectedSequence++;
			checked++;
		}
		if (checked != toSequence - fromSequence + 1) {
			return invalidResult(chainId, fromSequence, toSequence, checked, "SEQUENCE_GAP");
		}
		return new AuditArchiveVerificationVO(chainId, fromSequence, toSequence, checked, true, null);
	}

	public byte[] exportChain(@Nullable Long tenantId, long fromSequence, long toSequence) {
		String chainId = chainId(tenantId);
		validateRange(fromSequence, toSequence, MAX_EXPORT_ROWS);
		List<AuditArchiveEntry> entries = this.gateway.archiveWindow(chainId, fromSequence, toSequence);
		List<String> columns = List.of("chainId", "sequence", "eventId", "previousHash", "entryHash", "eventJson");
		Map<String, String> labels = new LinkedHashMap<>();
		columns.forEach(column -> labels.put(column, column));
		List<Map<String, Object>> rows = new ArrayList<>();
		for (AuditArchiveEntry entry : entries) {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("chainId", entry.chainId());
			row.put("sequence", entry.sequence());
			row.put("eventId", entry.eventId());
			row.put("previousHash", entry.previousHash());
			row.put("entryHash", entry.entryHash());
			row.put("eventJson", entry.eventJson());
			rows.add(row);
		}
		return ProtectedCsv.encode(columns, labels, rows);
	}

	public int verifyLatest(int perChain) {
		if (perChain < 1 || perChain > MAX_VERIFY_RANGE) {
			throw new IllegalArgumentException("每链验证条数无效");
		}
		LxTenant platform = LxTenant.platformWide(1L, "platform", 0L);
		return TenantContextHolder.callWith(platform, () -> {
			int invalid = 0;
			for (AuditArchiveHead head : this.gateway.archiveHeads()) {
				long from = Math.max(1, head.sequence() - perChain + 1);
				if (!verifyChain(head.tenantId(), from, head.sequence()).valid()) {
					invalid++;
				}
			}
			return invalid;
		});
	}

	private String chainId(@Nullable Long tenantId) {
		LxTenant tenant = TenantContextHolder.require();
		if (!tenant.platformWide()) {
			if (tenantId != null && !tenantId.equals(tenant.tenantId())) {
				throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "审计归档不能越过当前租户");
			}
			return "tenant:" + tenant.tenantId();
		}
		return tenantId == null ? "global" : "tenant:" + tenantId;
	}

	private static @Nullable String validateEntry(AuditArchiveEntry entry, String expectedChainId) {
		String expectedHash = AuditJson.hash(entry.previousHash() + "\n" + entry.sequence() + "\n"
			+ entry.eventJson());
		if (!expectedHash.equals(entry.entryHash())) {
			return "ENTRY_HASH_MISMATCH";
		}
		if (!expectedChainId.equals(entry.chainId())) {
			return "CHAIN_ID_MISMATCH";
		}
		AuditEvent event;
		try {
			event = AuditJson.decode(entry.eventJson());
		}
		catch (IllegalArgumentException invalid) {
			return "EVENT_JSON_INVALID";
		}
		if (!entry.eventId().toString().equals(event.eventId())) {
			return "EVENT_ID_MISMATCH";
		}
		if (!Objects.equals(entry.tenantId(), event.tenantId())) {
			return "TENANT_ID_MISMATCH";
		}
		String eventChainId = event.tenantId() == null ? "global" : "tenant:" + event.tenantId();
		if (!eventChainId.equals(entry.chainId())) {
			return "CHAIN_ID_MISMATCH";
		}
		return null;
	}

	private static void validateRange(long fromSequence, long toSequence, int maximum) {
		if (fromSequence < 1 || toSequence < fromSequence || toSequence - fromSequence + 1 > maximum) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "审计归档区间无效或超过上限");
		}
	}

	private static AuditArchiveVerificationVO invalidResult(String chainId, long fromSequence,
			long toSequence, long checked, String reasonCode) {
		return new AuditArchiveVerificationVO(chainId, fromSequence, toSequence, checked, false, reasonCode);
	}
}
