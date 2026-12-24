package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySummary;
import com.lucidx.system.domain.model.value.ApiKeySyncLease;
import org.jspecify.annotations.Nullable;

/**
 * API-Key 绑定与授权关系持久化端口。
 */
public interface ApiKeyBindGateway {

	Optional<ApiKeyBind> findById(long id);

	/** 门户认证没有租户上下文，按全局唯一 AppKey 定位绑定。 */
	Optional<ApiKeyBind> findByAppKey(String appKey);

	/**
	 * AppKey 全局唯一（含已删除记录），需要跨租户查询
	 */
	boolean existsByAppKey(String appKey);

	boolean existsByCustomerCode(String customerCode);

	PageResult<ApiKeySummary> page(@Nullable String keyword, @Nullable Integer status,
		@Nullable Integer bindStatus, int pageNum, int pageSize, @Nullable String orderBy,
		@Nullable String orderDirection);

	default PageResult<ApiKeySummary> page(@Nullable String keyword, @Nullable Integer status,
		@Nullable Integer bindStatus, int pageNum, int pageSize) {
		return page(keyword, status, bindStatus, pageNum, pageSize, null, null);
	}

	Optional<ApiKeySummary> summary(long id);

	void insert(ApiKeyBind bind);

	/**
	 * 乐观锁更新：版本不匹配抛 CONFLICT
	 */
	void update(ApiKeyBind bind);

	/** 只更新密文和版本；存在活跃同步租约、待删除操作或乐观锁冲突时返回 false。 */
	boolean updateSecretCipher(long id, long expectedVersion, String expectedCipher, String newCipher);

	/**
	 * 按 id + version 物理删除 API-Key 绑定记录
	 */
	void delete(ApiKeyBind bind);

	/** 不指定新操作时恢复尚未完成的操作。 */
	Optional<ApiKeySyncLease> claim(long id, ApiKeySyncLease.@Nullable Action action);

	boolean owns(ApiKeySyncLease lease);

	void settle(ApiKeySyncLease lease, boolean delivered);

	void invalidate(long id);

	List<Long> findAuthorizedRouteIds(long bindId);

	void replaceAuthorizedRoutes(long bindId, List<Long> routeIds);

	void deleteAuthorizedRoutes(long bindId);

	/** 内部联动分页扫描。用户、租户筛选值为 0 表示未限定该项。 */
	List<ApiKeyBindRef> references(long userId, long tenantId, long afterId);

	Optional<ApiKeyBindRef> lockDue(long intervalMillis);

}
