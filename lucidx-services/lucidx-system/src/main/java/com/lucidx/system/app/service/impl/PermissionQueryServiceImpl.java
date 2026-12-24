package com.lucidx.system.app.service.impl;

import java.util.List;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.support.PolicySubjects;
import com.lucidx.system.domain.model.entity.Role;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PermissionQueryServiceImpl implements PermissionQueryService {
	private final PolicySubjects subjects;

	public PermissionQueryServiceImpl(PolicySubjects subjects) {
		this.subjects = subjects;
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public PermissionSnapshotDTO snapshot(long tenantId, long userId) {
		// 签发令牌时版本尚未产生，使用数据库当前版本作为快照键。
		return this.subjects.resolve(tenantId, userId, null, "auth:token:issue", PermissionSnapshotDTO.class,
				grants -> {
			List<String> roleCodes = grants.roles().stream()
				.map(Role::getRoleCode)
				.sorted()
				.toList();
			List<String> permissions = grants.operations().values().stream()
				.flatMap(operations -> operations.stream())
				.distinct()
				.sorted()
				.toList();
			return new PermissionSnapshotDTO(
				userId,
				tenantId,
				grants.tenant().getTenantCode(),
				roleCodes,
				permissions,
					grants.tenant().getSessionVersion(),
					grants.userSessionVersion()
			);
		});
	}
}
