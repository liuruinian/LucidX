package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * API-Key 绑定与授权关系持久化端口。
 */
public interface ApiKeyBindGateway {

    Optional<ApiKeyBind> findById(long id);

    /** AppKey 全局唯一（含已删除记录），需要跨租户查询 */
    boolean existsByAppKey(String appKey);

    boolean existsByCustomerCode(String customerCode);

    PageResult<ApiKeyBind> page(String keyword, Integer status, Integer bindStatus, int pageNum, int pageSize);

    void insert(ApiKeyBind bind);

    /** 乐观锁更新：版本不匹配抛 CONFLICT */
    void update(ApiKeyBind bind);

    /** 逻辑删除并同时置 status=0 / bind_status=0 / user_id=null 以满足数据库约束 */
    void delete(ApiKeyBind bind, String operator, OffsetDateTime now);

    void updateSyncStatus(long id, String syncStatus, String message, OffsetDateTime at);

    List<Long> findAuthorizedRouteIds(long bindId);

    void replaceAuthorizedRoutes(long bindId, List<Long> routeIds);

    void deleteAuthorizedRoutes(long bindId);

    List<ApiKeyBindRef> listRefsByUser(long userId);

    List<ApiKeyBindRef> listAllRefs();
}
