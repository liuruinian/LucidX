package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySummary;
import com.lucidx.system.domain.model.value.ApiKeySyncLease;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindDO;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRefRow;
import com.lucidx.system.infrastructure.mapper.ApiKeyBindMapper;
import com.lucidx.system.infrastructure.mapper.ApiKeyRouteMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * API-Key 绑定持久化适配器。
 */
@Component
public class ApiKeyBindGatewayImpl implements ApiKeyBindGateway {

	private final ApiKeyBindMapper bindMapper;
	private final ApiKeyRouteMapper routeMapper;

	public ApiKeyBindGatewayImpl(ApiKeyBindMapper bindMapper, ApiKeyRouteMapper routeMapper) {
		this.bindMapper = bindMapper;
		this.routeMapper = routeMapper;
	}

	@Override
	public Optional<ApiKeyBind> findById(long id) {
		return Optional.ofNullable(this.bindMapper.selectBindRowById(id)).map(ApiKeyBindConverter::toDomain);
	}

	@Override
	public Optional<ApiKeyBind> findByAppKey(String appKey) {
		return Optional.ofNullable(this.bindMapper.selectBindRowByAppKey(appKey))
			.map(ApiKeyBindConverter::toDomain);
	}

	@Override
	public boolean existsByAppKey(String appKey) {
		return this.bindMapper.countByAppKeyIncludingDeleted(appKey) > 0;
	}

	@Override
	public boolean existsByCustomerCode(String customerCode) {
		return this.bindMapper.exists(Wrappers.<ApiKeyBindDO>lambdaQuery()
			.eq(ApiKeyBindDO::getCustomerCode, customerCode));
	}

	@Override
	public PageResult<ApiKeySummary> page(@Nullable String keyword, @Nullable Integer status,
			@Nullable Integer bindStatus, int pageNum, int pageSize, @Nullable String orderBy,
			@Nullable String orderDirection) {
		IPage<ApiKeySummary> page = this.bindMapper.selectBindPage(
			new Page<>(pageNum, pageSize), null, keyword, status, bindStatus,
			orderBy == null ? null : orderBy.trim().toLowerCase(Locale.ROOT),
			"DESC".equalsIgnoreCase(orderDirection));
		return PageResult.of(List.copyOf(page.getRecords()), page.getTotal(), pageNum, pageSize);
	}

	@Override
	public Optional<ApiKeySummary> summary(long id) {
		return this.bindMapper.selectBindPage(new Page<>(1, 1, false), id, null, null, null, null, false)
			.getRecords().stream().findFirst();
	}

	@Override
	public void insert(ApiKeyBind bind) {
		try {
			this.bindMapper.insert(ApiKeyBindConverter.toDataObject(bind));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "AppKey 或同租户客户编码已存在", failure);
		}
	}

	@Override
	public void update(ApiKeyBind bind) {
		ApiKeyBindDO patch = new ApiKeyBindDO();
		patch.setCustomerName(bind.getCustomerName());
		patch.setCustomerType(bind.getCustomerType());
		patch.setContactPerson(bind.getContactPerson());
		patch.setContactPhone(bind.getContactPhone());
		patch.setContactEmail(bind.getContactEmail());
		patch.setRegion(bind.getRegion());
		patch.setSecretKey(bind.getSecretKey());
		patch.setBindStatus(bind.getBindStatus());
		patch.setBindBy(bind.getBindBy());
		patch.setStatus(bind.getStatus());
		patch.setRemark(bind.getRemark());
		if (bind.getExtJson() != null) {
			patch.setExtJson(bind.getExtJson());
		}
		int rows = this.bindMapper.update(patch, Wrappers.<ApiKeyBindDO>lambdaUpdate()
			.eq(ApiKeyBindDO::getId, bind.getId())
			.eq(ApiKeyBindDO::getVersion, bind.getVersion())
			.set(ApiKeyBindDO::getUserId, bind.getUserId())
			.set(ApiKeyBindDO::getBindTime, bind.getBindTime())
			.set(ApiKeyBindDO::getUnbindTime, bind.getUnbindTime())
			.apply("(sync_until is null or sync_until <= statement_timestamp())")
			.apply("sync_action <> 'DELETE'")
			.set(bind.getExtJson() == null, ApiKeyBindDO::getExtJson, null)
			.setSql("version = version + 1"));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
		}
	}

	@Override
	public boolean updateSecretCipher(long id, long expectedVersion, String expectedCipher, String newCipher) {
		return this.bindMapper.updateSecretCipher(id, expectedVersion, expectedCipher, newCipher) == 1;
	}

	@Override
	public void delete(ApiKeyBind bind) {
		int rows = this.bindMapper.delete(Wrappers.<ApiKeyBindDO>lambdaQuery()
			.eq(ApiKeyBindDO::getId, bind.getId())
			.eq(ApiKeyBindDO::getVersion, bind.getVersion()));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
		}
	}

	@Override
	@Transactional
	public Optional<ApiKeySyncLease> claim(long id, ApiKeySyncLease.@Nullable Action action) {
		String owner = UUID.randomUUID().toString();
		String operation = action == null ? "RESUME" : action.name();
		if (this.bindMapper.claim(id, owner, operation) != 1) {
			return Optional.empty();
		}
		String actual = this.bindMapper.ownedAction(id, owner);
		if (actual == null) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 同步租约已失效");
		}
		return Optional.of(new ApiKeySyncLease(id, owner, ApiKeySyncLease.Action.valueOf(actual)));
	}

	@Override
	public boolean owns(ApiKeySyncLease lease) {
		return lease.action().name().equals(this.bindMapper.ownedAction(lease.id(), lease.owner()));
	}

	@Override
	@Transactional
	public void settle(ApiKeySyncLease lease, boolean delivered) {
		if (this.bindMapper.settle(lease.id(), lease.owner(), delivered) != 1) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 同步租约已失效");
		}
		if (delivered && lease.action() == ApiKeySyncLease.Action.DELETE) {
			ApiKeyBind bind = findById(lease.id()).orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
			this.routeMapper.deleteByBindId(lease.id());
			delete(bind);
		}
	}

	@Override
	public void invalidate(long id) {
		this.bindMapper.invalidate(id);
	}

	@Override
	public List<Long> findAuthorizedRouteIds(long bindId) {
		requireBinding(bindId);
		return List.copyOf(this.routeMapper.selectRouteIds(bindId));
	}

	@Override
	@Transactional
	public void replaceAuthorizedRoutes(long bindId, List<Long> routeIds) {
		requireBinding(bindId);
		List<Long> requested = routeIds == null ? List.of() : routeIds.stream().distinct().toList();
		this.routeMapper.deleteByBindId(bindId);
		for (int start = 0; start < requested.size(); start += 500) {
			int end = Math.min(start + 500, requested.size());
			this.routeMapper.insertBatch(bindId, requested.subList(start, end));
		}
	}

	@Override
	@Transactional
	public void deleteAuthorizedRoutes(long bindId) {
		requireBinding(bindId);
		this.routeMapper.deleteByBindId(bindId);
	}

	@Override
	public List<ApiKeyBindRef> references(long userId, long tenantId, long afterId) {
		return this.bindMapper.references(userId, tenantId, afterId).stream().map(this::toRef).toList();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<ApiKeyBindRef> lockDue(long intervalMillis) {
		return Optional.ofNullable(this.bindMapper.lockDue(intervalMillis)).map(this::toRef);
	}

	private void requireBinding(long id) {
		ApiKeyBind bind = findById(id).orElse(null);
		if (bind == null || (TenantContextHolder.require().platformWide()
				&& !TenantContextHolder.tenantId().equals(bind.getTenantId()))) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户");
		}
	}

	private ApiKeyBindRef toRef(ApiKeyBindRefRow row) {
		return new ApiKeyBindRef(row.getId(), row.getTenantId(), row.getTenantCode());
	}
}
