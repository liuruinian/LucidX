package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.service.ApiKeyCommandService;
import com.lucidx.system.app.service.ApiKeySyncService;
import com.lucidx.system.app.service.support.ApiKeyGenerator;
import com.lucidx.system.app.service.support.ApiKeyJsonSupport;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.entity.User;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * API-Key 写用例实现。
 */
@Service
public class ApiKeyCommandServiceImpl implements ApiKeyCommandService {

    private final ApiKeyBindGateway bindGateway;
    private final OpenApiRouteGateway routeGateway;
    private final UserGateway userGateway;
    private final ApiKeySyncService syncService;
    private final ApiKeySecretCipher secretCipher;
    private final ApiKeyJsonSupport jsonSupport;
    private final ApisixAdminPort apisixAdmin;

    public ApiKeyCommandServiceImpl(ApiKeyBindGateway bindGateway, OpenApiRouteGateway routeGateway,
                                    UserGateway userGateway, ApiKeySyncService syncService,
                                    ApiKeySecretCipher secretCipher, ApiKeyJsonSupport jsonSupport,
                                    ApisixAdminPort apisixAdmin) {
        this.bindGateway = bindGateway;
        this.routeGateway = routeGateway;
        this.userGateway = userGateway;
        this.syncService = syncService;
        this.secretCipher = secretCipher;
        this.jsonSupport = jsonSupport;
        this.apisixAdmin = apisixAdmin;
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:create", targetType = "APIKEY", fromResult = true)
    public ApiKeySecretVO create(ApiKeyCreateCmd cmd) {
        jsonSupport.validateExtJson(cmd.getExtJson());
        if (bindGateway.existsByCustomerCode(cmd.getCustomerCode().trim())) {
            throw new ServiceException(ErrorCode.CONFLICT, "当前租户下客户编码已存在: " + cmd.getCustomerCode());
        }
        apisixAdmin.preflight();
        String appKey = nextUniqueAppKey();
        String plaintextSecret = ApiKeyGenerator.generateSecret();
        String cipher = secretCipher.encrypt(plaintextSecret);
        ApiKeyBind bind = ApiKeyBind.create(IdGenerator.nextId(), appKey, cipher,
            cmd.getCustomerCode(), cmd.getCustomerName(), cmd.getCustomerType(), cmd.getContactPerson(),
            cmd.getContactPhone(), cmd.getContactEmail(), cmd.getRegion(), cmd.getRemark(), cmd.getExtJson());
        bindGateway.insert(bind);
        syncService.createConsumer(bind, plaintextSecret);

        ApiKeySecretVO vo = new ApiKeySecretVO();
        vo.setId(bind.getId());
        vo.setAppKey(bind.getAppKey());
        vo.setSecret(plaintextSecret);
        vo.setMessage("Secret 仅展示一次，请立即保存；APISIX Consumer 与 HMAC 凭证已同步");
        return vo;
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:update", targetType = "APIKEY")
    public void update(ApiKeyUpdateCmd cmd) {
        jsonSupport.validateExtJson(cmd.getExtJson());
        ApiKeyBind bind = requireBind(cmd.getId());
        ApiKeyBind updated = bind.updateInfo(cmd.getCustomerName(), cmd.getCustomerType(), cmd.getContactPerson(),
            cmd.getContactPhone(), cmd.getContactEmail(), cmd.getRegion(), cmd.getRemark(), cmd.getExtJson());
        bindGateway.update(updated);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:delete", targetType = "APIKEY")
    public void delete(long id) {
        ApiKeyBind bind = requireBind(id);
        syncService.deleteConsumer(bind);
        bindGateway.deleteAuthorizedRoutes(id);
        bindGateway.delete(bind);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:rotate", targetType = "APIKEY")
    public ApiKeySecretVO rotateSecret(long id) {
        ApiKeyBind bind = requireBind(id);
        String plaintextSecret = ApiKeyGenerator.generateSecret();
        String cipher = secretCipher.encrypt(plaintextSecret);
        ApiKeyBind updated = bind.rotateSecret(cipher);
        bindGateway.update(updated);
        syncService.rotateCredential(updated, plaintextSecret);

        ApiKeySecretVO vo = new ApiKeySecretVO();
        vo.setId(updated.getId());
        vo.setAppKey(updated.getAppKey());
        vo.setSecret(plaintextSecret);
        vo.setMessage("Secret 已轮换，旧 Secret 已立即失效");
        return vo;
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:bind", targetType = "APIKEY")
    public void bind(long id, ApiKeyBindCmd cmd) {
        ApiKeyBind bind = requireBind(id);
        long tenantId = bind.getTenantId() != null ? bind.getTenantId() : TenantContextHolder.tenantId();
        User user = userGateway.findByIdAndTenant(cmd.getUserId(), tenantId)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
                "绑定用户不存在或不属于当前租户: " + cmd.getUserId()));
        if (!user.active()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "只能绑定当前租户启用状态的用户");
        }
        ApiKeyBind updated = bind.bind(user.getId(), currentOperator(), OffsetDateTime.now());
        bindGateway.update(updated);
        syncService.syncBind(updated);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:unbind", targetType = "APIKEY")
    public void unbind(long id) {
        ApiKeyBind bind = requireBind(id);
        ApiKeyBind updated = bind.unbind(currentOperator(), OffsetDateTime.now());
        bindGateway.update(updated);
        syncService.syncBind(updated);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:status", targetType = "APIKEY")
    public void changeStatus(long id, ApiKeyStatusCmd cmd) {
        ApiKeyBind bind = requireBind(id);
        ApiKeyBind updated = bind.changeStatus(cmd.getStatus());
        bindGateway.update(updated);
        syncService.syncBind(updated);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation = "system:apikey:authorize", targetType = "APIKEY")
    public ApiKeySyncResultVO saveRoutes(long id, ApiKeyAuthorizeCmd cmd) {
        ApiKeyBind bind = requireBind(id);
        List<Long> requested = cmd.getRouteIds() == null ? List.of()
            : cmd.getRouteIds().stream().filter(java.util.Objects::nonNull).distinct().toList();
        Set<Long> activeIds = routeGateway.listActive().stream().map(OpenApiRoute::getId).collect(Collectors.toSet());
        List<Long> invalid = requested.stream().filter(routeId -> !activeIds.contains(routeId)).toList();
        if (!invalid.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "包含不存在或未启用的路由: " + invalid);
        }
        bindGateway.replaceAuthorizedRoutes(id, requested);
        ApiKeyBind synced = syncService.syncBind(bind);
        return toSyncResult(synced, syncService.effectiveRouteKeys(bind));
    }

    @Override
    @com.lucidx.common.audit.Audited(operation = "system:apikey:sync", targetType = "APIKEY")
    public ApiKeySyncResultVO sync(long id) {
        ApiKeyBind bind = requireBind(id);
        try {
            ApiKeyBind synced = syncService.syncBind(bind);
            return toSyncResult(synced, syncService.effectiveRouteKeys(bind));
        } catch (RuntimeException e) {
            bindGateway.updateSyncStatus(id, "FAILED", truncate(e.getMessage()), OffsetDateTime.now());
            throw e;
        }
    }

    private ApiKeyBind requireBind(long id) {
        return bindGateway.findById(id)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户: " + id));
    }

    private String nextUniqueAppKey() {
        for (int i = 0; i < 8; i++) {
            String candidate = ApiKeyGenerator.generateAppKey();
            if (!bindGateway.existsByAppKey(candidate)) {
                return candidate;
            }
        }
        throw new ServiceException(ErrorCode.SYSTEM_ERROR, "生成唯一 AppKey 失败，请重试");
    }

    private ApiKeySyncResultVO toSyncResult(ApiKeyBind bind, List<String> effectiveRoutes) {
        ApiKeySyncResultVO vo = new ApiKeySyncResultVO();
        vo.setId(bind.getId());
        vo.setAppKey(bind.getAppKey());
        vo.setSyncStatus(bind.getSyncStatus());
        vo.setSyncMessage(bind.getSyncMessage());
        vo.setLastSyncAt(bind.getLastSyncAt());
        vo.setEffectiveRoutes(effectiveRoutes);
        return vo;
    }

    private String currentOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null) {
            return "";
        }
        String name = authentication.getName();
        return name.length() > 64 ? name.substring(0, 64) : name;
    }

    private String truncate(String message) {
        if (message == null || message.isBlank()) {
            return "同步失败";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
