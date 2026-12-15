package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Tenant;

import java.util.List;
import java.util.Optional;

/**
 * 租户持久化端口。
 *
 * <p>领域层只描述「要什么数据」，不关心 MyBatis-Plus；分页实现放在 infrastructure，
 * 换存储时改的只有适配器。</p>
 */
public interface TenantGateway {

    Optional<Tenant> findById(long tenantId);

    Optional<Tenant> findByCode(String tenantCode);

    boolean existsByCode(String tenantCode);

    PageResult<Tenant> page(String keyword, String status, int pageNum, int pageSize);

    /** 新建：编码唯一性由数据库部分唯一索引兜底，冲突时抛 {@code ErrorCode.CONFLICT} */
    void insert(Tenant tenant);

    /** 全字段更新（名称/状态/有效期/人数上限/会话版本） */
    void update(Tenant tenant);

    /** 逻辑删除：把 del_flag 置 1，保留历史便于审计 */
    void deleteById(long tenantId);

    /** 用户名初始化等场景需要一次性拿全量启用租户 */
    List<Tenant> listActive();

    /**
     * 递增会话版本（权限变更时调用）：不改变状态，只让旧令牌失效。
     *
     * <p>为什么单独一个方法：角色/资源授权变更与启停是两件事，
     * 但两者对令牌的影响一样——用户必须重新登录才能拿到新权限。</p>
     */
    void bumpSessionVersion(long tenantId);
}
