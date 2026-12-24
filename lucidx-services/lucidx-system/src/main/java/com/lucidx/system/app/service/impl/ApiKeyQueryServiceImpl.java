package com.lucidx.system.app.service.impl;

import java.util.List;

import com.lucidx.common.audit.AuditArchivePolicy;
import com.lucidx.common.audit.AuditFailurePolicy;
import com.lucidx.common.audit.AuditSensitivity;
import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ApiKeyPageQuery;
import com.lucidx.system.app.service.ApiKeyQueryService;
import com.lucidx.system.app.vo.ApiKeyAuthorizationVO;
import com.lucidx.system.app.vo.ApiKeyCredentialVO;
import com.lucidx.system.app.vo.ApiKeyVO;
import com.lucidx.system.app.vo.BindUserVO;
import com.lucidx.system.app.vo.OpenApiRouteVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.value.ApiKeySummary;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * API-Key 读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class ApiKeyQueryServiceImpl implements ApiKeyQueryService {

	private final ApiKeyBindGateway bindGateway;
	private final OpenApiRouteGateway routeGateway;
	private final UserGateway userGateway;

	public ApiKeyQueryServiceImpl(ApiKeyBindGateway bindGateway, OpenApiRouteGateway routeGateway,
			UserGateway userGateway) {
		this.bindGateway = bindGateway;
		this.routeGateway = routeGateway;
		this.userGateway = userGateway;
	}

	@Override
	public PageResult<ApiKeyVO> page(ApiKeyPageQuery query) {
		PageResult<ApiKeySummary> page = this.bindGateway.page(query.getKeyword(), query.getStatus(),
			query.getBindStatus(), query.getPageNum(), query.getPageSize(), query.getOrderBy(),
			query.getOrderDirection());
		List<ApiKeyVO> records = page.records().stream().map(this::toVO).toList();
		return PageResult.of(records, page.total(), page.pageNum(), page.pageSize());
	}

	@Override
	@Audited(operation = "system:apikey:detail", targetType = "APIKEY",
		sensitivity = AuditSensitivity.SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_OPEN,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public ApiKeyVO detail(long id) {
		return toVO(requireBind(id));
	}

	@Override
	@Audited(operation = "system:apikey:credential", targetType = "APIKEY",
		sensitivity = AuditSensitivity.SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_OPEN,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public ApiKeyCredentialVO credential(long id) {
		ApiKeySummary bind = requireBind(id);
		ApiKeyCredentialVO vo = new ApiKeyCredentialVO();
		vo.setId(bind.id());
		vo.setAppKey(bind.appKey());
		vo.setConsumerUsername(bind.appKey());
		vo.setCredentialId("lucidx-hmac-" + bind.appKey());
		vo.setCredentialKeyId(bind.appKey());
		vo.setStatus(bind.status());
		vo.setBindStatus(bind.bindStatus());
		vo.setUserId(bind.userId());
		vo.setBindUsername(bind.bindUsername());
		vo.setBindNickname(bind.bindNickname());
		vo.setSyncStatus(bind.syncStatus());
		vo.setSyncMessage(bind.syncMessage());
		vo.setLastSyncAt(bind.lastSyncAt());
		return vo;
	}

	@Override
	@Transactional
	@Audited(operation = "system:apikey:authorization", targetType = "APIKEY",
		sensitivity = AuditSensitivity.HIGHLY_SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_CLOSED,
		archivePolicy = AuditArchivePolicy.HASH_CHAIN)
	public ApiKeyAuthorizationVO authorization(long id) {
		ApiKeySummary bind = requireBind(id);
		ApiKeyAuthorizationVO vo = new ApiKeyAuthorizationVO();
		vo.setBindId(bind.id());
		vo.setAuthorizedRouteIds(this.bindGateway.findAuthorizedRouteIds(bind.id()));
		vo.setRoutes(this.routeGateway.listActive().stream().map(this::toRouteVO).toList());
		return vo;
	}

	@Override
	public List<BindUserVO> bindableUsers(String keyword) {
		return this.userGateway.page(keyword, "ACTIVE", 1, 100).records().stream().map(user -> {
			BindUserVO vo = new BindUserVO();
			vo.setId(user.getId());
			vo.setUsername(user.getUsername());
			vo.setNickname(user.getNickname());
			return vo;
		}).toList();
	}

	private ApiKeySummary requireBind(long id) {
		return this.bindGateway.summary(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户: " + id));
	}

	private ApiKeyVO toVO(ApiKeySummary bind) {
		ApiKeyVO vo = new ApiKeyVO();
		vo.setId(bind.id());
		vo.setTenantId(bind.tenantId());
		vo.setTenantCode(bind.tenantCode());
		vo.setCustomerCode(bind.customerCode());
		vo.setCustomerName(bind.customerName());
		vo.setCustomerType(bind.customerType());
		vo.setContactPerson(bind.contactPerson());
		vo.setContactPhone(bind.contactPhone());
		vo.setContactEmail(bind.contactEmail());
		vo.setRegion(bind.region());
		vo.setAppKey(bind.appKey());
		vo.setUserId(bind.userId());
		vo.setBindUsername(bind.bindUsername());
		vo.setBindNickname(bind.bindNickname());
		vo.setBindStatus(bind.bindStatus());
		vo.setBindTime(bind.bindTime());
		vo.setUnbindTime(bind.unbindTime());
		vo.setBindBy(bind.bindBy());
		vo.setStatus(bind.status());
		vo.setSyncStatus(bind.syncStatus());
		vo.setSyncMessage(bind.syncMessage());
		vo.setLastSyncAt(bind.lastSyncAt());
		vo.setRemark(bind.remark());
		vo.setExtJson(bind.extJson());
		vo.setAuthorizedRouteCount(bind.authorizedRouteCount());
		vo.setVersion(bind.version());
		vo.setCreatedAt(bind.createdAt());
		vo.setUpdatedAt(bind.updatedAt());
		return vo;
	}

	private OpenApiRouteVO toRouteVO(OpenApiRoute route) {
		return OpenApiRouteServiceImpl.toVO(route);
	}
}
