package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * API-Key 客户身份绑定聚合根。
 *
 * <p>租户归属由持久化层拦截器维护；领域对象保留只读的 tenantId/tenantCode 仅供展示与跨租户对账，
 * 不参与写入。AppKey 与密钥密文一经创建不可改租户，Secret 只能通过 {@link #rotateSecret(String)} 轮换。</p>
 */
public class ApiKeyBind {

    private static final Pattern CUSTOMER_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final Pattern APP_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._:@-]{1,128}$");

    private final Long id;
    private final Long tenantId;
    private final String tenantCode;
    private final String customerCode;
    private final String customerName;
    private final String customerType;
    private final String contactPerson;
    private final String contactPhone;
    private final String contactEmail;
    private final String region;
    private final String appKey;
    private final String secretKey;
    private final Long userId;
    private final int bindStatus;
    private final OffsetDateTime bindTime;
    private final OffsetDateTime unbindTime;
    private final String bindBy;
    private final int status;
    private final String syncStatus;
    private final String syncMessage;
    private final OffsetDateTime lastSyncAt;
    private final String remark;
    private final String extJson;
    private final long version;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;

    private ApiKeyBind(Long id, Long tenantId, String tenantCode, String customerCode, String customerName,
                       String customerType, String contactPerson, String contactPhone, String contactEmail,
                       String region, String appKey, String secretKey, Long userId, int bindStatus,
                       OffsetDateTime bindTime, OffsetDateTime unbindTime, String bindBy, int status,
                       String syncStatus, String syncMessage, OffsetDateTime lastSyncAt, String remark,
                       String extJson, long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.tenantCode = tenantCode;
        this.customerCode = customerCode;
        this.customerName = customerName;
        this.customerType = customerType;
        this.contactPerson = contactPerson;
        this.contactPhone = contactPhone;
        this.contactEmail = contactEmail;
        this.region = region;
        this.appKey = appKey;
        this.secretKey = secretKey;
        this.userId = userId;
        this.bindStatus = bindStatus;
        this.bindTime = bindTime;
        this.unbindTime = unbindTime;
        this.bindBy = bindBy;
        this.status = status;
        this.syncStatus = syncStatus;
        this.syncMessage = syncMessage;
        this.lastSyncAt = lastSyncAt;
        this.remark = remark;
        this.extJson = extJson;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static ApiKeyBind create(Long id, String appKey, String secretKeyCipher, String customerCode,
                                    String customerName, String customerType, String contactPerson,
                                    String contactPhone, String contactEmail, String region, String remark,
                                    String extJson) {
        return new ApiKeyBind(
                Objects.requireNonNull(id, "id 不能为空"),
                null,
                null,
                normalizeCustomerCode(customerCode),
                normalizeName(customerName),
                normalizeOptional(customerType, "客户类型", 32),
                normalizeOptional(contactPerson, "联系人", 64),
                normalizeOptional(contactPhone, "联系电话", 32),
                normalizeOptional(contactEmail, "联系邮箱", 128),
                normalizeOptional(region, "所属区域", 64),
                normalizeAppKey(appKey),
                normalizeCipher(secretKeyCipher),
                null,
                0,
                null,
                null,
                "",
                1,
                "PENDING",
                null,
                null,
                normalizeOptional(remark, "备注", 500),
                normalizeExtJson(extJson),
                0L,
                null,
                null
        );
    }

    public static ApiKeyBind restore(Long id, Long tenantId, String tenantCode, String customerCode,
                                     String customerName, String customerType, String contactPerson,
                                     String contactPhone, String contactEmail, String region, String appKey,
                                     String secretKey, Long userId, int bindStatus, OffsetDateTime bindTime,
                                     OffsetDateTime unbindTime, String bindBy, int status, String syncStatus,
                                     String syncMessage, OffsetDateTime lastSyncAt, String remark, String extJson,
                                     long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, secretKey, userId, bindStatus, bindTime, unbindTime,
                bindBy, status, syncStatus, syncMessage, lastSyncAt, remark, extJson, version, createdAt, updatedAt);
    }

    public ApiKeyBind updateInfo(String newCustomerName, String newCustomerType, String newContactPerson,
                                 String newContactPhone, String newContactEmail, String newRegion,
                                 String newRemark, String newExtJson) {
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode,
                normalizeName(newCustomerName),
                normalizeOptional(newCustomerType, "客户类型", 32),
                normalizeOptional(newContactPerson, "联系人", 64),
                normalizeOptional(newContactPhone, "联系电话", 32),
                normalizeOptional(newContactEmail, "联系邮箱", 128),
                normalizeOptional(newRegion, "所属区域", 64),
                appKey, secretKey, userId, bindStatus, bindTime, unbindTime, bindBy, status,
                syncStatus, syncMessage, lastSyncAt,
                normalizeOptional(newRemark, "备注", 500),
                normalizeExtJson(newExtJson), version, createdAt, updatedAt);
    }

    public ApiKeyBind bind(long targetUserId, String operator, OffsetDateTime now) {
        if (targetUserId <= 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "绑定用户 ID 非法");
        }
        String actor = normalizeOperator(operator);
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, secretKey, targetUserId, 1, now, unbindTime, actor,
                status, syncStatus, syncMessage, lastSyncAt, remark, extJson, version, createdAt, updatedAt);
    }

    public ApiKeyBind unbind(String operator, OffsetDateTime now) {
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, secretKey, null, 0, bindTime, now,
                normalizeOperator(operator), status, syncStatus, syncMessage, lastSyncAt, remark, extJson,
                version, createdAt, updatedAt);
    }

    public ApiKeyBind changeStatus(int targetStatus) {
        validateStatus(targetStatus);
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, secretKey, userId, bindStatus, bindTime, unbindTime,
                bindBy, targetStatus, syncStatus, syncMessage, lastSyncAt, remark, extJson, version, createdAt,
                updatedAt);
    }

    public ApiKeyBind rotateSecret(String newSecretKeyCipher) {
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, normalizeCipher(newSecretKeyCipher), userId,
                bindStatus, bindTime, unbindTime, bindBy, status, syncStatus, syncMessage, lastSyncAt, remark,
                extJson, version, createdAt, updatedAt);
    }

    public ApiKeyBind withSyncState(String newSyncStatus, String newSyncMessage, OffsetDateTime at) {
        return new ApiKeyBind(id, tenantId, tenantCode, customerCode, customerName, customerType, contactPerson,
                contactPhone, contactEmail, region, appKey, secretKey, userId, bindStatus, bindTime, unbindTime,
                bindBy, status, newSyncStatus, normalizeSyncMessage(newSyncMessage), at, remark, extJson,
                version, createdAt, updatedAt);
    }

    public boolean activeForAccess() {
        return status == 1 && bindStatus == 1 && userId != null;
    }

    public boolean enabled() {
        return status == 1;
    }

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public String getTenantCode() {
        return tenantCode;
    }

    public String getCustomerCode() {
        return customerCode;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerType() {
        return customerType;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public String getRegion() {
        return region;
    }

    public String getAppKey() {
        return appKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public Long getUserId() {
        return userId;
    }

    public int getBindStatus() {
        return bindStatus;
    }

    public OffsetDateTime getBindTime() {
        return bindTime;
    }

    public OffsetDateTime getUnbindTime() {
        return unbindTime;
    }

    public String getBindBy() {
        return bindBy;
    }

    public int getStatus() {
        return status;
    }

    public String getSyncStatus() {
        return syncStatus;
    }

    public String getSyncMessage() {
        return syncMessage;
    }

    public OffsetDateTime getLastSyncAt() {
        return lastSyncAt;
    }

    public String getRemark() {
        return remark;
    }

    public String getExtJson() {
        return extJson;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    private static String normalizeCustomerCode(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!CUSTOMER_CODE_PATTERN.matcher(normalized).matches()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                    "客户编码必须是 1~64 位字母、数字或 . _ -");
        }
        return normalized;
    }

    private static String normalizeName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty() || normalized.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "客户名称不能为空且不超过 128 字符");
        }
        return normalized;
    }

    private static String normalizeOptional(String value, String label, int maxLength) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > maxLength) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, label + "不能超过 " + maxLength + " 字符");
        }
        return normalized;
    }

    private static String normalizeOperator(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.length() > 64 ? normalized.substring(0, 64) : normalized;
    }

    private static String normalizeAppKey(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!APP_KEY_PATTERN.matcher(normalized).matches()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "AppKey 格式非法");
        }
        return normalized;
    }

    private static String normalizeCipher(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!normalized.startsWith("AK:")) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "Secret 密文格式非法");
        }
        return normalized;
    }

    private static String normalizeExtJson(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.length() > 8192) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 不能超过 8192 字节");
        }
        if (!normalized.startsWith("{")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "扩展 JSON 必须是对象");
        }
        return normalized;
    }

    private static void validateStatus(int value) {
        if (value != 0 && value != 1) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 0 或 1");
        }
    }

    private static String normalizeSyncMessage(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        return normalized.length() > 500 ? normalized.substring(0, 500) : normalized;
    }
}
