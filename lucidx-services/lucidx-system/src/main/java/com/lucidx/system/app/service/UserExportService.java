package com.lucidx.system.app.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.datascope.ProtectedCsv;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.entity.UserFields;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 首批同步用户 CSV 导出。限量、租户过滤及字段权限先验证，不创建缓存或异步明文结果。
 */
@Service
public class UserExportService {
	private static final int MAX_ROWS = 1000;
	private static final List<String> BASE = List.of("id", "username", "nickname", "status");
	private static final Map<String, String> LABELS = Map.of("id", "用户主键", "username", "用户名", "nickname", "昵称",
		"status", "状态", "email", "邮箱", "mobile", "手机号");
	private final UserGateway users;
	private final FieldGuard guard;

	public UserExportService(UserGateway users, FieldGuard guard) {
		this.users = users;
		this.guard = guard;
	}

	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:export", targetType = "USER_EXPORT", targetIndex = -1)
	public byte[] export(String keyword, String status, List<String> requested) {
		if (TenantContextHolder.require().platformWide()) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "用户导出必须限定到具体租户");
		}
		FieldPolicySnapshot policy = this.guard.policy(UserFields.EXPORT);
		List<String> columns = new ArrayList<>(requested == null || requested.isEmpty() ? BASE : requested);
		if (requested == null || requested.isEmpty()) {
			UserFields.DEFINITIONS.stream().filter(def -> policy.access(def.permissionPrefix())
					.read() != FieldAccess.Read.HIDDEN)
				.forEach(def -> columns.add(def.name()));
		}
		if (columns.size() > 6 || columns.stream().distinct().count() != columns.size()
			|| !LABELS.keySet().containsAll(columns)) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "导出列无效、重复或超出白名单");
			}
		for (FieldDefinition definition : UserFields.DEFINITIONS) {
			if (columns.contains(definition.name()) && policy.access(definition.permissionPrefix())
					.read() == FieldAccess.Read.HIDDEN) {
				throw new ServiceException(ErrorCode.FORBIDDEN, "无权导出字段 " + definition.name());
			}
		}
		PageResult<User> page = this.users.page(keyword, status, 1, MAX_ROWS + 1);
		if (page.total() > MAX_ROWS) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "用户导出最多 1000 条，请缩小筛选范围");
		}
		if (!policy.equals(this.guard.policy(UserFields.EXPORT))) {
			throw new ServiceException(ErrorCode.SESSION_VERSION_MISMATCH, "字段权限已变更，请重新发起导出");
		}
		List<Map<String, Object>> rows = page.records().stream().map(user -> {
			Map<String, Object> values = new LinkedHashMap<>();
			values.put("id", user.getId());
			values.put("username", user.getUsername());
			values.put("nickname", user.getNickname());
			values.put("status", user.getStatus());
			values.put("email", user.getEmail());
			values.put("mobile", user.getMobile());
			return this.guard.project(values, UserFields.DEFINITIONS, policy);
		}).toList();
		return ProtectedCsv.encode(columns, LABELS, rows);
	}
}
