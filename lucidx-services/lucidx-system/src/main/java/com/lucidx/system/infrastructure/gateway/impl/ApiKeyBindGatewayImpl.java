package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindDO;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRefRow;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRow;
import com.lucidx.system.infrastructure.mapper.ApiKeyBindMapper;
import com.lucidx.system.infrastructure.mapper.ApiKeyRouteMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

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
        return Optional.ofNullable(bindMapper.selectBindRowById(id)).map(ApiKeyBindConverter::toDomain);
    }

    @Override
    public boolean existsByAppKey(String appKey) {
        return bindMapper.countByAppKeyIncludingDeleted(appKey) > 0;
    }

    @Override
    public boolean existsByCustomerCode(String customerCode) {
        return bindMapper.exists(Wrappers.<ApiKeyBindDO>lambdaQuery()
                .eq(ApiKeyBindDO::getCustomerCode, customerCode));
    }

    @Override
    public PageResult<ApiKeyBind> page(String keyword, Integer status, Integer bindStatus,
                                       int pageNum, int pageSize) {
        IPage<ApiKeyBindRow> page = bindMapper.selectBindPage(new Page<>(pageNum, pageSize),
                keyword, status, bindStatus);
        List<ApiKeyBind> records = page.getRecords().stream().map(ApiKeyBindConverter::toDomain).toList();
        return PageResult.of(records, page.getTotal(), pageNum, pageSize);
    }

    @Override
    public void insert(ApiKeyBind bind) {
        try {
            bindMapper.insert(ApiKeyBindConverter.toDataObject(bind));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT, "AppKey 或同租户客户编码已存在");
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
        patch.setSyncStatus(bind.getSyncStatus());
        patch.setRemark(bind.getRemark());
        if (bind.getExtJson() != null) {
            patch.setExtJson(bind.getExtJson());
        }
        int rows = bindMapper.update(patch, Wrappers.<ApiKeyBindDO>lambdaUpdate()
                .eq(ApiKeyBindDO::getId, bind.getId())
                .eq(ApiKeyBindDO::getVersion, bind.getVersion())
                .set(ApiKeyBindDO::getUserId, bind.getUserId())
                .set(ApiKeyBindDO::getBindTime, bind.getBindTime())
                .set(ApiKeyBindDO::getUnbindTime, bind.getUnbindTime())
                .set(ApiKeyBindDO::getSyncMessage, bind.getSyncMessage())
                .set(ApiKeyBindDO::getLastSyncAt, bind.getLastSyncAt())
                .set(bind.getExtJson() == null, ApiKeyBindDO::getExtJson, null)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
        }
    }

    @Override
    public void delete(ApiKeyBind bind, String operator, OffsetDateTime now) {
        ApiKeyBindDO patch = new ApiKeyBindDO();
        int rows = bindMapper.update(patch, Wrappers.<ApiKeyBindDO>lambdaUpdate()
                .eq(ApiKeyBindDO::getId, bind.getId())
                .eq(ApiKeyBindDO::getVersion, bind.getVersion())
                .set(ApiKeyBindDO::getDelFlag, "1")
                .set(ApiKeyBindDO::getStatus, 0)
                .set(ApiKeyBindDO::getBindStatus, 0)
                .set(ApiKeyBindDO::getUserId, null)
                .set(ApiKeyBindDO::getUnbindTime, now)
                .set(ApiKeyBindDO::getBindBy, operator)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.CONFLICT, "API-Key 已被其他操作修改，请刷新后重试");
        }
    }

    @Override
    public void updateSyncStatus(long id, String syncStatus, String message, OffsetDateTime at) {
        bindMapper.update(null, Wrappers.<ApiKeyBindDO>lambdaUpdate()
                .eq(ApiKeyBindDO::getId, id)
                .set(ApiKeyBindDO::getSyncStatus, syncStatus)
                .set(ApiKeyBindDO::getSyncMessage, message)
                .set(ApiKeyBindDO::getLastSyncAt, at));
    }

    @Override
    public List<Long> findAuthorizedRouteIds(long bindId) {
        return routeMapper.selectRouteIds(bindId);
    }

    @Override
    @Transactional
    public void replaceAuthorizedRoutes(long bindId, List<Long> routeIds) {
        routeMapper.deleteByBindId(bindId);
        if (routeIds == null) {
            return;
        }
        routeIds.stream().distinct().forEach(routeId -> routeMapper.insert(bindId, routeId));
    }

    @Override
    public void deleteAuthorizedRoutes(long bindId) {
        routeMapper.deleteByBindId(bindId);
    }

    @Override
    public List<ApiKeyBindRef> listRefsByUser(long userId) {
        return bindMapper.selectRefsByUser(userId).stream().map(this::toRef).toList();
    }

    @Override
    public List<ApiKeyBindRef> listAllRefs() {
        return bindMapper.selectAllRefs().stream().map(this::toRef).toList();
    }

    private ApiKeyBindRef toRef(ApiKeyBindRefRow row) {
        return new ApiKeyBindRef(row.getId(), row.getTenantId(), row.getTenantCode());
    }
}
