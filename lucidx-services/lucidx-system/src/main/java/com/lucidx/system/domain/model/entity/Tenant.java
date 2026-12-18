package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;

import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 租户聚合根。
 *
 * <p>不可变：所有变更都返回新实例。这样做不是为了"纯粹"，而是因为
 * {@code sessionVersion} 与状态是绑定的——可变对象很容易出现"状态改了、版本没加"，
 * 于是旧 JWT 还能继续用，权限变更不生效。</p>
 *
 * <p>两条硬规则写在领域里而不是 Service 里：</p>
 * <ul>
 *   <li>平台租户不可停用/删除（停用平台租户等于把整个入口关掉）</li>
 *   <li>任何改变鉴权语义的变更（启停）必须递增 {@code sessionVersion}</li>
 * </ul>
 */
public class Tenant {

    /**
     * 平台租户类型：唯一允许出现跨租户只读视图的租户
     */
    public static final String TYPE_PLATFORM = "PLATFORM";

    /**
     * 普通企业租户
     */
    public static final String TYPE_ENTERPRISE = "ENTERPRISE";

    /**
     * 编码规则：小写字母开头，允许数字、下划线、中划线。
     *
     * <p>这个值会进 JWT claim、日志 MDC 与 Redis key 前缀，所以不能允许空格、斜杠、中文——
     * 一旦允许，Redis key 前缀与日志检索都会出问题。</p>
     */
    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]{1,63}$");

    private final Long id;
    private final String tenantCode;
    private final String tenantName;
    private final String tenantType;
    private final String isolationMode;
    private final String schemaName;
    private final String dsKey;
    private final String status;
    private final OffsetDateTime expireAt;
    private final Integer maxUsers;
    private final long sessionVersion;
    private final String contactPerson;
    private final String contactPhone;
    private final String boundDomain;
    private final Long packageId;

    private Tenant(Long id, String tenantCode, String tenantName, String tenantType, String isolationMode,
                   String schemaName, String dsKey, String status, OffsetDateTime expireAt,
                   Integer maxUsers, long sessionVersion, String contactPerson, String contactPhone,
                   String boundDomain, Long packageId) {
        this.id = id;
        this.tenantCode = tenantCode;
        this.tenantName = tenantName;
        this.tenantType = tenantType;
        this.isolationMode = isolationMode;
        this.schemaName = schemaName;
        this.dsKey = dsKey;
        this.status = status;
        this.expireAt = expireAt;
        this.maxUsers = maxUsers;
        this.sessionVersion = sessionVersion;
        this.contactPerson = contactPerson;
        this.contactPhone = contactPhone;
        this.boundDomain = boundDomain;
        this.packageId = packageId;
    }

    /**
     * 新建租户：会话版本固定从 0 开始（对应实施计划 S3-5 的验收口径）。
     */
    public static Tenant create(Long id, String tenantCode, String tenantName, String tenantType,
                                String isolationMode, String schemaName, String dsKey,
                                OffsetDateTime expireAt, Integer maxUsers) {
        return create(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            expireAt, maxUsers, "", "", "");
    }

    public static Tenant create(Long id, String tenantCode, String tenantName, String tenantType,
                                String isolationMode, String schemaName, String dsKey,
                                OffsetDateTime expireAt, Integer maxUsers,
                                String contactPerson, String contactPhone, String boundDomain) {
        String type = normalizeType(tenantType);
        String mode = IsolationMode.fromCode(isolationMode).name();
        validateCode(tenantCode);
        validateName(tenantName);
        if (TYPE_PLATFORM.equals(type) && !LxConstants.PLATFORM_TENANT_CODE.equals(tenantCode)) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                "平台租户编码必须是 " + LxConstants.PLATFORM_TENANT_CODE);
        }
        if (IsolationMode.SCHEMA.name().equals(mode) && (schemaName == null || schemaName.isBlank())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "SCHEMA 隔离必须指定 schemaName");
        }
        if (IsolationMode.DATASOURCE.name().equals(mode) && (dsKey == null || dsKey.isBlank())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "DATASOURCE 隔离必须指定 dsKey");
        }
        validateMaxUsers(maxUsers);
        return new Tenant(id, tenantCode, tenantName, type, mode, schemaName, dsKey,
            LxConstants.STATUS_ACTIVE, expireAt, maxUsers, 0L,
            normalizeContactPerson(contactPerson), normalizeContactPhone(contactPhone),
            normalizeDomain(boundDomain), null);
    }

    /**
     * 从持久化层重建：不做业务校验，避免历史数据一读就抛异常
     */
    public static Tenant restore(Long id, String tenantCode, String tenantName, String tenantType,
                                 String isolationMode, String schemaName, String dsKey, String status,
                                 OffsetDateTime expireAt, Integer maxUsers, long sessionVersion) {
        return restore(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey, status,
            expireAt, maxUsers, sessionVersion, "", "", "", null);
    }

    public static Tenant restore(Long id, String tenantCode, String tenantName, String tenantType,
                                 String isolationMode, String schemaName, String dsKey, String status,
                                 OffsetDateTime expireAt, Integer maxUsers, long sessionVersion,
                                 String contactPerson, String contactPhone, String boundDomain,
                                 Long packageId) {
        return new Tenant(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            status, expireAt, maxUsers, sessionVersion, contactPerson, contactPhone,
            boundDomain, packageId);
    }

    private static void validateCode(String tenantCode) {
        if (tenantCode == null || !CODE_PATTERN.matcher(tenantCode).matches()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                "租户编码必须是小写字母开头、仅含小写字母/数字/下划线/中划线，长度 2~64");
        }
    }

    private static void validateName(String tenantName) {
        if (tenantName == null || tenantName.isBlank() || tenantName.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "租户名称不能为空且不超过 128 字符");
        }
    }

    private static void validateMaxUsers(Integer maxUsers) {
        if (maxUsers != null && maxUsers <= 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "人数上限必须大于 0");
        }
    }

    private static String normalizeContactPerson(String contactPerson) {
        String value = contactPerson == null ? "" : contactPerson.trim();
        if (value.length() > 64) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "联系人不超过 64 字符");
        }
        return value;
    }

    private static String normalizeContactPhone(String contactPhone) {
        String value = contactPhone == null ? "" : contactPhone.trim();
        if (value.length() > 32) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "联系电话不超过 32 字符");
        }
        return value;
    }

    private static String normalizeDomain(String boundDomain) {
        String value = boundDomain == null ? "" : boundDomain.trim().toLowerCase();
        if (value.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "绑定域名不超过 128 字符");
        }
        if (!value.isEmpty() && !value.matches("^[a-z0-9][a-z0-9.-]{0,127}$")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "绑定域名格式不正确");
        }
        return value;
    }

    private static String normalizeType(String tenantType) {
        if (tenantType == null || tenantType.isBlank()) {
            return TYPE_ENTERPRISE;
        }
        String upper = tenantType.trim().toUpperCase();
        if (!TYPE_PLATFORM.equals(upper) && !TYPE_ENTERPRISE.equals(upper)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "租户类型只能是 PLATFORM 或 ENTERPRISE");
        }
        return upper;
    }

    private static String normalizeStatus(String status) {
        String upper = status == null ? "" : status.trim().toUpperCase();
        if (!LxConstants.STATUS_ACTIVE.equals(upper) && !LxConstants.STATUS_DISABLED.equals(upper)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
        }
        return upper;
    }

    /**
     * 改名称：不影响鉴权，因此不递增会话版本
     */
    public Tenant rename(String newName) {
        validateName(newName);
        return new Tenant(id, tenantCode, newName, tenantType, isolationMode, schemaName, dsKey,
            status, expireAt, maxUsers, sessionVersion, contactPerson, contactPhone,
            boundDomain, packageId);
    }

    /**
     * 改有效期与人数上限：同样不影响鉴权语义
     */
    public Tenant limit(OffsetDateTime newExpireAt, Integer newMaxUsers) {
        validateMaxUsers(newMaxUsers);
        return new Tenant(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            status, newExpireAt, newMaxUsers, sessionVersion, contactPerson, contactPhone,
            boundDomain, packageId);
    }

    /**
     * 改联系人信息：不影响鉴权语义
     */
    public Tenant updateContact(String newContactPerson, String newContactPhone, String newBoundDomain) {
        return new Tenant(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            status, expireAt, maxUsers, sessionVersion, normalizeContactPerson(newContactPerson),
            normalizeContactPhone(newContactPhone), normalizeDomain(newBoundDomain), packageId);
    }

    /**
     * 绑定/解绑产品包：权限池同步与会话版本由应用层负责；平台租户固定不绑定
     */
    public Tenant bindPackage(Long newPackageId) {
        if (platform() && newPackageId != null) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台租户不允许绑定产品包");
        }
        if (newPackageId != null && newPackageId <= 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "产品包主键不合法");
        }
        return new Tenant(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            status, expireAt, maxUsers, sessionVersion, contactPerson, contactPhone,
            boundDomain, newPackageId);
    }

    /**
     * 启停租户：必须递增 {@code sessionVersion}，让该租户所有在途令牌立即失效。
     *
     * <p>目标状态与当前一致时原样返回，不递增——幂等操作不应把在线用户踢下线。</p>
     */
    public Tenant changeStatus(String targetStatus) {
        String target = normalizeStatus(targetStatus);
        if (target.equals(status)) {
            return this;
        }
        if (platform() && !LxConstants.STATUS_ACTIVE.equals(target)) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台租户不允许停用");
        }
        return new Tenant(id, tenantCode, tenantName, tenantType, isolationMode, schemaName, dsKey,
            target, expireAt, maxUsers, sessionVersion + 1, contactPerson, contactPhone,
            boundDomain, packageId);
    }

    /**
     * 删除前校验：平台租户不可删除
     */
    public void checkDeletable() {
        if (platform()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台租户不允许删除");
        }
    }

    public boolean platform() {
        return TYPE_PLATFORM.equals(tenantType);
    }

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equals(status);
    }

    /**
     * 到期判定：null 表示长期有效，与 {@code TenantInfoDTO} 口径一致
     */
    public boolean expired(OffsetDateTime now) {
        return expireAt != null && !expireAt.isAfter(now);
    }

    public Long getId() {
        return id;
    }

    public String getTenantCode() {
        return tenantCode;
    }

    public String getTenantName() {
        return tenantName;
    }

    public String getTenantType() {
        return tenantType;
    }

    public String getIsolationMode() {
        return isolationMode;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public String getDsKey() {
        return dsKey;
    }

    public String getStatus() {
        return status;
    }

    public OffsetDateTime getExpireAt() {
        return expireAt;
    }

    public Integer getMaxUsers() {
        return maxUsers;
    }

    public long getSessionVersion() {
        return sessionVersion;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public String getBoundDomain() {
        return boundDomain;
    }

    public Long getPackageId() {
        return packageId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Tenant tenant && Objects.equals(id, tenant.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
