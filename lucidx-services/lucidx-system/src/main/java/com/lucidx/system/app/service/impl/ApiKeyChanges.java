package com.lucidx.system.app.service.impl;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.service.support.ApiKeyGenerator;
import com.lucidx.system.app.service.support.ApiKeyJsonSupport;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.value.ApiKeySyncLease;
import com.lucidx.system.domain.model.value.ApiKeySyncLease.Action;
import org.jspecify.annotations.Nullable;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只负责持久化本地变更、登记投递意图和审计。返回后才能访问管理面。 */
@Service
@Transactional
public class ApiKeyChanges {

	private final ApiKeyBindGateway bindGateway;

	private final OpenApiRouteGateway routeGateway;

	private final UserGateway userGateway;

	private final ApiKeyJsonSupport jsonSupport;

	public ApiKeyChanges(ApiKeyBindGateway bindGateway, OpenApiRouteGateway routeGateway,
			UserGateway userGateway, ApiKeyJsonSupport jsonSupport) {
		this.bindGateway = bindGateway;
		this.routeGateway = routeGateway;
		this.userGateway = userGateway;
		this.jsonSupport = jsonSupport;
	}

	@Audited(operation = "system:apikey:create", targetType = "APIKEY", fromResult = true)
	public ApiKeySyncLease create(ApiKeyCreateCmd cmd, String cipher) {
		this.jsonSupport.validateExtJson(cmd.getExtJson());
		if (this.bindGateway.existsByCustomerCode(cmd.getCustomerCode().trim())) {
			throw new ServiceException(ErrorCode.CONFLICT, "当前租户下客户编码已存在: " + cmd.getCustomerCode());
		}
		String appKey = nextUniqueAppKey();
		ApiKeyBind bind = ApiKeyBind.create(IdGenerator.nextId(), appKey, cipher,
			cmd.getCustomerCode(), cmd.getCustomerName(), cmd.getCustomerType(), cmd.getContactPerson(),
			cmd.getContactPhone(), cmd.getContactEmail(), cmd.getRegion(), cmd.getRemark(), cmd.getExtJson());
		this.bindGateway.insert(bind);
		return claim(bind.getId(), Action.CREDENTIAL);
	}

	@Audited(operation = "system:apikey:update", targetType = "APIKEY")
	public void update(ApiKeyUpdateCmd cmd) {
		this.jsonSupport.validateExtJson(cmd.getExtJson());
		ApiKeyBind bind = requireVersion(cmd.getId(), cmd.getExpectedVersion());
		if (cmd.getExpectedVersion() != null && cmd.getExpectedVersion() != bind.getVersion()) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
		}
		ApiKeyBind updated = bind.updateInfo(cmd.getCustomerName(), cmd.getCustomerType(),
			cmd.getContactPerson(),
			cmd.getContactPhone(), cmd.getContactEmail(), cmd.getRegion(), cmd.getRemark(), cmd.getExtJson());
		this.bindGateway.update(updated);
	}

	@Audited(operation = "system:apikey:delete", targetType = "APIKEY")
	public ApiKeySyncLease delete(long id) {
		return delete(id, null);
	}

	public ApiKeySyncLease delete(long id, @Nullable Long expectedVersion) {
		ApiKeyBind bind = requireVersion(id, expectedVersion);
		if (bind.enabled()) {
			this.bindGateway.update(bind.changeStatus(0));
		}
		return claim(id, Action.DELETE);
	}

	@Audited(operation = "system:apikey:rotate", targetType = "APIKEY")
	public ApiKeySyncLease rotateSecret(long id, String cipher) {
		return rotateSecret(id, cipher, null);
	}

	public ApiKeySyncLease rotateSecret(long id, String cipher, @Nullable Long expectedVersion) {
		ApiKeyBind bind = requireVersion(id, expectedVersion);
		this.bindGateway.update(bind.rotateSecret(cipher));
		return claim(id, Action.CREDENTIAL);
	}

	@Audited(operation = "system:apikey:bind", targetType = "APIKEY")
	public ApiKeySyncLease bind(long id, ApiKeyBindCmd cmd) {
		ApiKeyBind bind = requireVersion(id, cmd.getExpectedVersion());
		long tenantId = bind.getTenantId() != null ? bind.getTenantId() : TenantContextHolder.tenantId();
		User user = this.userGateway.findByIdAndTenant(cmd.getUserId(), tenantId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
				"绑定用户不存在或不属于当前租户: " + cmd.getUserId()));
		if (!user.active()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "只能绑定当前租户启用状态的用户");
		}
		ApiKeyBind updated = bind.bind(user.getId(), currentOperator(), OffsetDateTime.now());
		this.bindGateway.update(updated);
		return claim(id, Action.LABELS);
	}

	@Audited(operation = "system:apikey:unbind", targetType = "APIKEY")
	public ApiKeySyncLease unbind(long id) {
		return unbind(id, null);
	}

	public ApiKeySyncLease unbind(long id, @Nullable Long expectedVersion) {
		ApiKeyBind bind = requireVersion(id, expectedVersion);
		ApiKeyBind updated = bind.unbind(currentOperator(), OffsetDateTime.now());
		this.bindGateway.update(updated);
		return claim(id, Action.LABELS);
	}

	@Audited(operation = "system:apikey:status", targetType = "APIKEY")
	public ApiKeySyncLease changeStatus(long id, ApiKeyStatusCmd cmd) {
		ApiKeyBind bind = requireVersion(id, cmd.getExpectedVersion());
		ApiKeyBind updated = bind.changeStatus(cmd.getStatus());
		this.bindGateway.update(updated);
		return claim(id, Action.LABELS);
	}

	@Audited(operation = "system:apikey:authorize", targetType = "APIKEY")
	public ApiKeySyncLease saveRoutes(long id, ApiKeyAuthorizeCmd cmd) {
		requireVersion(id, cmd.getExpectedVersion());
		List<Long> requested = cmd.getRouteIds() == null ? List.of()
			: cmd.getRouteIds().stream().filter(Objects::nonNull).distinct().toList();
		Set<Long> activeIds = this.routeGateway.listActive().stream()
			.map(OpenApiRoute::getId).collect(Collectors.toSet());
		List<Long> invalid = requested.stream().filter(routeId -> !activeIds.contains(routeId)).toList();
		if (!invalid.isEmpty()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "包含不存在或未启用的路由: " + invalid);
		}
		this.bindGateway.replaceAuthorizedRoutes(id, requested);
		return claim(id, Action.LABELS);
	}

	@Audited(operation = "system:apikey:sync", targetType = "APIKEY")
	public ApiKeySyncLease resume(long id) {
		requireBind(id);
		return claim(id, null);
	}

	private ApiKeySyncLease claim(long id, @Nullable Action action) {
		return this.bindGateway.claim(id, action)
			.orElseThrow(() -> new ServiceException(ErrorCode.CONFLICT, "API-Key 正在同步或待删除"));
	}

	private ApiKeyBind requireBind(long id) {
		return this.bindGateway.findById(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户: " + id));
	}

	private ApiKeyBind requireVersion(long id, @Nullable Long expectedVersion) {
		ApiKeyBind bind = requireBind(id);
		if (expectedVersion != null && expectedVersion.longValue() != bind.getVersion()) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
		}
		return bind;
	}

	private String nextUniqueAppKey() {
		for (int index = 0; index < 8; index++) {
			String candidate = ApiKeyGenerator.generateAppKey();
			if (!this.bindGateway.existsByAppKey(candidate)) {
				return candidate;
			}
		}
		throw new ServiceException(ErrorCode.SYSTEM_ERROR, "生成唯一 AppKey 失败，请重试");
	}

	private String currentOperator() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || authentication.getName() == null) {
			return "";
		}
		String name = authentication.getName();
		return name.length() > 64 ? name.substring(0, 64) : name;
	}

}
