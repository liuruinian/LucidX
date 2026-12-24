package com.lucidx.system.domain.gateway;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Tenant;
import org.jspecify.annotations.Nullable;

/**
 * 租户持久化端口。
 *
 * <p>领域层只描述「要什么数据」，不关心 MyBatis-Plus；分页实现放在 infrastructure，
 * 换存储时改的只有适配器。</p>
 */
public interface TenantGateway {

	Optional<Tenant> findById(long tenantId);

	Optional<PolicyTenant> findForPolicy(long tenantId);

	Optional<AccessSnapshot> findAccess(long tenantId);

	Optional<AccessSnapshot> findAccessByCode(String tenantCode);

	/** 每次鉴权从当前事务读取，不缓存联系人、绑定域名等管理信息。 */
	record AccessSnapshot(Long tenantId, String tenantCode, String tenantName,
			String tenantType, String isolationMode, @Nullable String schemaName, @Nullable String dsKey,
			String status, @Nullable OffsetDateTime expireAt, Long sessionVersion) {
	}

	record PolicyTenant(Tenant tenant, String revision) {
	}

	/** 当前页按租户汇总的账号占用及资料版本，禁止返回用户明细。 */
	record Usage(Long tenantId, Long usedAccounts, @Nullable OffsetDateTime updatedAt, Long sessionVersion) {
		public String revision() {
			return (this.updatedAt == null ? "" : this.updatedAt.toInstant().toString()) + "/" + this.sessionVersion;
		}
	}

	List<Usage> usage(List<Long> tenantIds);

	/** 返回仍然引用目标企业的核心数据类别，不读取凭据和业务内容。 */
	List<String> dependencies(long tenantId);

	Optional<Tenant> findByCode(String tenantCode);

	boolean existsByCode(String tenantCode);

	PageResult<Tenant> page(@Nullable String keyword, @Nullable String status, @Nullable String validity,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection);

	default PageResult<Tenant> page(@Nullable String keyword, @Nullable String status, @Nullable String validity,
			int pageNum, int pageSize) {
		return page(keyword, status, validity, pageNum, pageSize, null, null);
	}

	/**
	 * 新建：编码唯一性由数据库部分唯一索引兜底，冲突时抛 {@code ErrorCode.CONFLICT}
	 */
	void insert(Tenant tenant);

	/**
	 * 全字段更新（名称/状态/有效期/人数上限/联系人/绑定域名/会话版本）
	 */
	default void update(Tenant tenant) {
		update(tenant, tenant.getSessionVersion());
	}

	void update(Tenant tenant, long expectedVersion);

	/**
	 * 仅更新租户绑定的产品包主键（允许置空）
	 */
	void updatePackageId(long tenantId, Long packageId);

	/**
	 * 物理删除租户记录，并清理其权限池关系
	 */
	void deleteById(long tenantId);

	/**
	 * 绑定到该产品包的租户数量（全局表查询）
	 */
	long countByPackageId(long packageId);

	/**
	 * 绑定到该产品包的租户主键（产品包修改后同步权限池用）
	 */
	List<Long> findIdsByPackageId(long packageId);

	/**
	 * 用户名初始化等场景需要一次性拿全量启用租户
	 */
	List<Tenant> listActive();

	/** 写事务内先锁定租户，再读取权限池及受影响的角色授权。 */
	void lockPermissions(long tenantId);

	/**
	 * 递增会话版本（权限变更时调用）：不改变状态，只让旧令牌失效。
	 *
	 * <p>为什么单独一个方法：角色/资源授权变更与启停是两件事，
	 * 但两者对令牌的影响一样——用户必须重新登录才能拿到新权限。</p>
	 */
	void bumpSessionVersion(long tenantId);
}
