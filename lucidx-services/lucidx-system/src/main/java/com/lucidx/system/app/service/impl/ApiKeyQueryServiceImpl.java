package com.lucidx.system.app.service.impl;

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
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
        PageResult<ApiKeyBind> page = bindGateway.page(query.getKeyword(), query.getStatus(),
                query.getBindStatus(), query.getPageNum(), query.getPageSize());
        List<ApiKeyVO> records = page.records().stream().map(this::toVO).toList();
        return PageResult.of(records, page.total(), page.pageNum(), page.pageSize());
    }

    @Override
    public ApiKeyVO detail(long id) {
        return toVO(requireBind(id));
    }

    @Override
    public ApiKeyCredentialVO credential(long id) {
        ApiKeyBind bind = requireBind(id);
        ApiKeyCredentialVO vo = new ApiKeyCredentialVO();
        vo.setId(bind.getId());
        vo.setAppKey(bind.getAppKey());
        vo.setConsumerUsername(bind.getAppKey());
        vo.setCredentialId("lucidx-hmac-" + bind.getAppKey());
        vo.setCredentialKeyId(bind.getAppKey());
        vo.setStatus(bind.getStatus());
        vo.setBindStatus(bind.getBindStatus());
        vo.setUserId(bind.getUserId());
        fillBindUser(vo, bind.getUserId());
        vo.setSyncStatus(bind.getSyncStatus());
        vo.setSyncMessage(bind.getSyncMessage());
        vo.setLastSyncAt(bind.getLastSyncAt());
        return vo;
    }

    @Override
    public ApiKeyAuthorizationVO authorization(long id) {
        ApiKeyBind bind = requireBind(id);
        ApiKeyAuthorizationVO vo = new ApiKeyAuthorizationVO();
        vo.setBindId(bind.getId());
        vo.setAuthorizedRouteIds(bindGateway.findAuthorizedRouteIds(bind.getId()));
        vo.setRoutes(routeGateway.listActive().stream().map(this::toRouteVO).toList());
        return vo;
    }

    @Override
    public List<BindUserVO> bindableUsers(String keyword) {
        return userGateway.page(keyword, "ACTIVE", 1, 100).records().stream().map(user -> {
            BindUserVO vo = new BindUserVO();
            vo.setId(user.getId());
            vo.setUsername(user.getUsername());
            vo.setNickname(user.getNickname());
            return vo;
        }).toList();
    }

    private ApiKeyBind requireBind(long id) {
        return bindGateway.findById(id)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户: " + id));
    }

    private ApiKeyVO toVO(ApiKeyBind bind) {
        ApiKeyVO vo = new ApiKeyVO();
        vo.setId(bind.getId());
        vo.setTenantId(bind.getTenantId());
        vo.setTenantCode(bind.getTenantCode());
        vo.setCustomerCode(bind.getCustomerCode());
        vo.setCustomerName(bind.getCustomerName());
        vo.setCustomerType(bind.getCustomerType());
        vo.setContactPerson(bind.getContactPerson());
        vo.setContactPhone(bind.getContactPhone());
        vo.setContactEmail(bind.getContactEmail());
        vo.setRegion(bind.getRegion());
        vo.setAppKey(bind.getAppKey());
        vo.setUserId(bind.getUserId());
        fillBindUser(vo, bind.getUserId());
        vo.setBindStatus(bind.getBindStatus());
        vo.setBindTime(bind.getBindTime());
        vo.setUnbindTime(bind.getUnbindTime());
        vo.setBindBy(bind.getBindBy());
        vo.setStatus(bind.getStatus());
        vo.setSyncStatus(bind.getSyncStatus());
        vo.setSyncMessage(bind.getSyncMessage());
        vo.setLastSyncAt(bind.getLastSyncAt());
        vo.setRemark(bind.getRemark());
        vo.setExtJson(bind.getExtJson());
        vo.setAuthorizedRouteCount(bindGateway.findAuthorizedRouteIds(bind.getId()).size());
        vo.setVersion(bind.getVersion());
        vo.setCreatedAt(bind.getCreatedAt());
        vo.setUpdatedAt(bind.getUpdatedAt());
        return vo;
    }

    private void fillBindUser(ApiKeyVO vo, Long userId) {
        if (userId == null) {
            return;
        }
        userGateway.findById(userId).ifPresent(user -> {
            vo.setBindUsername(user.getUsername());
            vo.setBindNickname(user.getNickname());
        });
    }

    private void fillBindUser(ApiKeyCredentialVO vo, Long userId) {
        if (userId == null) {
            return;
        }
        userGateway.findById(userId).ifPresent(user -> {
            vo.setBindUsername(user.getUsername());
            vo.setBindNickname(user.getNickname());
        });
    }

    private OpenApiRouteVO toRouteVO(OpenApiRoute route) {
        return OpenApiRouteServiceImpl.toVO(route);
    }
}
