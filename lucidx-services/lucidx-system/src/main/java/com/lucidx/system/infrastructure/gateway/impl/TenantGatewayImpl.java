package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.event.PolicyChanged;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.infrastructure.dataobject.TenantDO;
import com.lucidx.system.infrastructure.mapper.TenantMapper;
import com.lucidx.system.infrastructure.mapper.TenantResourceMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户持久化适配器。
 *
 * <p>两个细节值得留意：</p>
 * <ul>
 *   <li>唯一性不先查后写：先 {@code existsByCode} 再 insert 有并发窗口，
 *       最终仍依赖库里的部分唯一索引；这里把 {@link DuplicateKeyException} 翻译成业务码，
 *       让上层拿到的错误语义稳定。</li>
 *   <li>更新走显式 SET：{@code updateById} 会忽略 null 字段，
 *       "把到期时间清空"这种操作会静默失败。</li>
 * </ul>
 */
@Component
public class TenantGatewayImpl implements TenantGateway {

	private final TenantMapper tenantMapper;
	private final TenantResourceMapper tenantResourceMapper;

	private final ApplicationEventPublisher events;

	public TenantGatewayImpl(
		TenantMapper tenantMapper,
		TenantResourceMapper tenantResourceMapper,
		ApplicationEventPublisher events
	) {
		this.tenantMapper = tenantMapper;
		this.tenantResourceMapper = tenantResourceMapper;
		this.events = events;
	}

	@Override
	public Optional<PolicyTenant> findForPolicy(long tenantId) {
		return Optional.ofNullable(this.tenantMapper.selectById(tenantId))
			.map(row -> new PolicyTenant(TenantConverter.toDomain(row), row.getPolicyRevision()));
	}

	@Override
	public Optional<AccessSnapshot> findAccess(long tenantId) {
		return Optional.ofNullable(this.tenantMapper.selectAccess(tenantId));
	}

	@Override
	public Optional<AccessSnapshot> findAccessByCode(String tenantCode) {
		if (tenantCode == null || tenantCode.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(this.tenantMapper.selectAccessByCode(tenantCode));
	}

	@Override
	public Optional<Tenant> findById(long tenantId) {
		return Optional.ofNullable(this.tenantMapper.selectById(tenantId)).map(TenantConverter::toDomain);
	}

	@Override
	public Optional<Tenant> findByCode(String tenantCode) {
		if (tenantCode == null || tenantCode.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(this.tenantMapper.selectOne(Wrappers.<TenantDO>lambdaQuery()
			.eq(TenantDO::getTenantCode, tenantCode)
			.last("limit 1"))).map(TenantConverter::toDomain);
	}

	@Override
	public boolean existsByCode(String tenantCode) {
		return this.tenantMapper.exists(Wrappers.<TenantDO>lambdaQuery()
			.eq(TenantDO::getTenantCode, tenantCode));
	}

	@Override
	public List<Usage> usage(List<Long> tenantIds) {
		return tenantIds.isEmpty() ? List.of() : List.copyOf(this.tenantMapper.usage(List.copyOf(tenantIds)));
	}

	@Override
	public List<String> dependencies(long tenantId) {
		return List.copyOf(this.tenantMapper.dependencies(tenantId));
	}

	@Override
	public PageResult<Tenant> page(@Nullable String keyword, @Nullable String status, @Nullable String validity,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection) {
		String pattern = keyword == null || keyword.isBlank() ? null
				: "%" + keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		LambdaQueryWrapper<TenantDO> wrapper = Wrappers.<TenantDO>lambdaQuery()
				// 大小写不敏感搜索：{0} 是参数占位符，不拼接字符串
				.and(pattern != null, query -> query
					.apply("lower(tenant_code) like lower({0})", pattern)
					.or()
					.apply("lower(tenant_name) like lower({0})", pattern)
					.or()
					.apply("lower(contact_person) like lower({0})", pattern))
				.eq(status != null && !status.isBlank(), TenantDO::getStatus, status)
				.isNull("UNLIMITED".equals(validity), TenantDO::getExpireAt)
				.apply("EXPIRED".equals(validity), "expire_at <= current_timestamp")
				.apply("EXPIRING".equals(validity),
					"expire_at > current_timestamp and expire_at <= current_timestamp + interval '720 hours'")
				;
		applyOrder(wrapper, orderBy, orderDirection);
		Page<TenantDO> page = this.tenantMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
		List<Tenant> records = page.getRecords().stream().map(TenantConverter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	private void applyOrder(LambdaQueryWrapper<TenantDO> wrapper, @Nullable String orderBy,
			@Nullable String orderDirection) {
		String field = orderBy == null ? "" : orderBy.trim().toLowerCase(Locale.ROOT);
		boolean desc = "DESC".equalsIgnoreCase(orderDirection);
		switch (field) {
			case "tenant_code" -> order(wrapper, desc, TenantDO::getTenantCode);
			case "tenant_name" -> order(wrapper, desc, TenantDO::getTenantName);
			case "status" -> order(wrapper, desc, TenantDO::getStatus);
			case "expire_at" -> order(wrapper, desc, TenantDO::getExpireAt);
			case "max_users" -> order(wrapper, desc, TenantDO::getMaxUsers);
			case "contact_person" -> order(wrapper, desc, TenantDO::getContactPerson);
			case "created_at" -> order(wrapper, desc, TenantDO::getCreatedAt);
			case "updated_at" -> order(wrapper, desc, TenantDO::getUpdatedAt);
			default -> wrapper.orderByDesc(TenantDO::getCreatedAt);
		}
		wrapper.orderByDesc(TenantDO::getId);
	}

	private void order(LambdaQueryWrapper<TenantDO> wrapper, boolean desc,
			com.baomidou.mybatisplus.core.toolkit.support.SFunction<TenantDO, ?> column) {
		if (desc) {
			wrapper.orderByDesc(column);
		}
		else {
			wrapper.orderByAsc(column);
		}
	}

	@Override
	public void insert(Tenant tenant) {
		try {
			this.tenantMapper.insert(TenantConverter.toDataObject(tenant));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户编码已存在: " + tenant.getTenantCode(), failure);
		}
	}

	@Override
	public void update(Tenant tenant, long expectedVersion) {
		// 传一个只带审计字段的实体，让 MetaObjectHandler 负责 updated_by / updated_at；
		// 业务列一律用显式 SET，避免 null 被忽略
		TenantDO patch = new TenantDO();
		int rows = this.tenantMapper.update(patch, Wrappers.<TenantDO>lambdaUpdate()
			.eq(TenantDO::getId, tenant.getId())
			.eq(TenantDO::getSessionVersion, expectedVersion)
			.set(TenantDO::getTenantName, tenant.getTenantName())
			.set(TenantDO::getStatus, tenant.getStatus())
			.set(TenantDO::getExpireAt, tenant.getExpireAt())
			.set(TenantDO::getMaxUsers, tenant.getMaxUsers())
			.set(TenantDO::getContactPerson, tenant.getContactPerson())
			.set(TenantDO::getContactPhone, tenant.getContactPhone())
			.set(TenantDO::getBoundDomain, tenant.getBoundDomain())
			.set(TenantDO::getPackageId, tenant.getPackageId())
			.set(TenantDO::getSessionVersion, tenant.getSessionVersion()));
		if (rows == 0) {
			if (findById(tenant.getId()).isEmpty()) {
				throw new ServiceException(ErrorCode.NOT_FOUND, "租户不存在或已删除: " + tenant.getId());
			}
			throw new ServiceException(ErrorCode.CONFLICT, "租户权限已变更，请重新加载");
		}
		if (expectedVersion != tenant.getSessionVersion()) {
			this.events.publishEvent(new PolicyChanged(tenant.getId()));
		}
	}

	@Override
	public void updatePackageId(long tenantId, Long packageId) {
		TenantDO patch = new TenantDO();
		int rows = this.tenantMapper.update(patch, Wrappers.<TenantDO>lambdaUpdate()
			.eq(TenantDO::getId, tenantId)
			.set(TenantDO::getPackageId, packageId));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "租户不存在或已删除: " + tenantId);
		}
	}

	@Override
	@Transactional
	public void deleteById(long tenantId) {
		int rows = this.tenantMapper.deleteById(tenantId);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "租户不存在或已删除: " + tenantId);
		}
		this.tenantResourceMapper.deleteByTenantId(tenantId);
	}

	@Override
	public long countByPackageId(long packageId) {
		return this.tenantMapper.selectCount(Wrappers.<TenantDO>lambdaQuery()
			.eq(TenantDO::getPackageId, packageId));
	}

	@Override
	public List<Long> findIdsByPackageId(long packageId) {
		return this.tenantMapper.selectList(Wrappers.<TenantDO>lambdaQuery()
				.select(TenantDO::getId)
				.eq(TenantDO::getPackageId, packageId)
				.orderByAsc(TenantDO::getId))
			.stream()
			.map(TenantDO::getId)
			.toList();
	}

	@Override
	public List<Tenant> listActive() {
		return this.tenantMapper.selectList(Wrappers.<TenantDO>lambdaQuery()
				.eq(TenantDO::getStatus, LxConstants.STATUS_ACTIVE)
				.orderByAsc(TenantDO::getId))
			.stream()
			.map(TenantConverter::toDomain)
			.toList();
	}

	@Override
	public void lockPermissions(long tenantId) {
		if (this.tenantMapper.lockPermissions(tenantId) == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "租户不存在");
		}
	}

	@Override
	public void bumpSessionVersion(long tenantId) {
		// 数据库侧自增而不是先读后写：并发授权变更时两者都提交会丢一次递增，
		// 旧令牌就继续有效了
		int rows = this.tenantMapper.update(null, Wrappers.<TenantDO>lambdaUpdate()
			.eq(TenantDO::getId, tenantId)
			.setSql("session_version = session_version + 1"));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId);
		}
		this.events.publishEvent(new PolicyChanged(tenantId));
	}
}
