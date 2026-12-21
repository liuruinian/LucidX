package com.lucidx.system.app.service;

import java.util.LinkedHashMap;
import java.util.Map;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldMasker;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.vo.UserVO;
import com.lucidx.system.domain.model.entity.UserFields;

import org.springframework.stereotype.Service;

/**
 * 列表、详情与前端元数据共用字段策略，原始值不会留在返回的 VO 中。
 */
@Service
public class UserFieldService {
	private final FieldGuard guard;

	public UserFieldService(FieldGuard guard) {
		this.guard = guard;
	}

	public Map<String, FieldAccess> metadata(String operation) {
		if (!UserFields.OPERATIONS.contains(operation)) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "不支持的用户字段操作");
		}
		FieldPolicySnapshot policy = this.guard.policy(operation);
		Map<String, FieldAccess> result = new LinkedHashMap<String, FieldAccess>();
		UserFields.DEFINITIONS.forEach(def -> result.put(def.name(), policy.access(def.permissionPrefix())));
		return Map.copyOf(result);
	}

	public Map<String, FieldAccess> readMetadata() {
		Map<String, FieldAccess> readable = metadata(UserFields.READ);
		Map<String, FieldAccess> writable = metadata(UserFields.UPDATE);
		Map<String, FieldAccess> result = new LinkedHashMap<String, FieldAccess>();
		readable.forEach((key, access) -> result.put(key,
				new FieldAccess(access.read(), writable.get(key).writable())));
		return Map.copyOf(result);
	}

	public void project(UserVO value, Map<String, FieldAccess> metadata) {
		value.setEmail((String) FieldMasker.protect(value.getEmail(), metadata.get("email"), UserFields.EMAIL.mask()));
		value.setMobile((String) FieldMasker.protect(value.getMobile(), metadata.get("mobile"),
				UserFields.MOBILE.mask()));
		value.setFieldAccess(Map.copyOf(metadata));
	}
}
