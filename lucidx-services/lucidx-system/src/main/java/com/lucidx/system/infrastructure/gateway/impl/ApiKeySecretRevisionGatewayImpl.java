package com.lucidx.system.infrastructure.gateway.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.ApiKeySecretRevisionGateway;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySecretRevision;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

/** 密文修订历史使用显式租户条件，避免平台批量任务意外跨租户写入。 */
@Component
public class ApiKeySecretRevisionGatewayImpl implements ApiKeySecretRevisionGateway {

	private final JdbcTemplate jdbc;

	public ApiKeySecretRevisionGatewayImpl(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<ApiKeyBindRef> activeReferences(long tenantId, long afterId) {
		String tenantFilter = tenantId > 0 ? "and r.tenant_id = ?" : "";
		List<Object> args = new ArrayList<>();
		args.add(afterId);
		if (tenantId > 0) {
			args.add(tenantId);
		}
		return this.jdbc.query("""
			select distinct on (r.bind_id) r.bind_id, r.tenant_id, t.tenant_code
			from lx_sys_apikey_secret_revision r
			join lx_sys_tenant t on t.id = r.tenant_id
			where r.rolled_back_at is null and r.bind_id > ?
			""" + tenantFilter + " order by r.bind_id limit 100",
			(RowMapper<ApiKeyBindRef>) (row, rowNum) -> new ApiKeyBindRef(row.getLong(1), row.getLong(2),
				row.getString(3)),
			args.toArray());
	}

	@Override
	public Optional<ApiKeySecretRevision> latestActive(long bindId) {
		boolean platformWide = TenantContextHolder.require().platformWide();
		String tenantFilter = platformWide ? "" : "and tenant_id = ?";
		List<Object> args = new ArrayList<>();
		args.add(bindId);
		if (!platformWide) {
			args.add(TenantContextHolder.require().tenantId());
		}
		List<ApiKeySecretRevision> rows = this.jdbc.query("""
			select id, bind_id, tenant_id, old_cipher, new_cipher
			from lx_sys_apikey_secret_revision
			where bind_id = ? and rolled_back_at is null
			""" + tenantFilter + " order by id desc limit 1",
			(RowMapper<ApiKeySecretRevision>) (row, rowNum) -> new ApiKeySecretRevision(row.getLong(1),
				row.getLong(2), row.getLong(3), row.getString(4), row.getString(5)),
			args.toArray());
		return rows.stream().findFirst();
	}

	@Override
	public void insert(long bindId, long tenantId, String oldCipher, String newCipher, String actor) {
		this.jdbc.update("""
			insert into lx_sys_apikey_secret_revision
				(bind_id, tenant_id, old_cipher, new_cipher, old_digest, new_digest, created_by)
			values (?, ?, ?, ?, ?, ?, ?)
			""", bindId, tenantId, oldCipher, newCipher, AuditJson.hash(oldCipher), AuditJson.hash(newCipher), actor);
	}

	@Override
	public void markActiveRolledBack(long bindId, String actor) {
		boolean platformWide = TenantContextHolder.require().platformWide();
		String tenantFilter = platformWide ? "" : "and tenant_id = ?";
		List<Object> args = new ArrayList<>();
		args.add(actor);
		args.add(bindId);
		if (!platformWide) {
			args.add(TenantContextHolder.require().tenantId());
		}
		this.jdbc.update("""
			update lx_sys_apikey_secret_revision
				set rolled_back_at = now(), rolled_back_by = ?
			where bind_id = ? and rolled_back_at is null
			""" + tenantFilter, args.toArray());
	}

	@Override
	public boolean markRolledBack(long revisionId, long bindId, String actor) {
		boolean platformWide = TenantContextHolder.require().platformWide();
		String tenantFilter = platformWide ? "" : "and tenant_id = ?";
		List<Object> args = new ArrayList<>();
		args.add(actor);
		args.add(revisionId);
		args.add(bindId);
		if (!platformWide) {
			args.add(TenantContextHolder.require().tenantId());
		}
		return this.jdbc.update("""
			update lx_sys_apikey_secret_revision
				set rolled_back_at = now(), rolled_back_by = ?
			where id = ? and bind_id = ? and rolled_back_at is null
			""" + tenantFilter, args.toArray()) == 1;
	}
}
