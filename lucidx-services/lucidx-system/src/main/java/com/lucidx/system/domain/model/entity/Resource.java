package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;

import java.util.Objects;
import java.util.Set;

/**
 * 统一资源树节点（DIR / MENU / BUTTON / API 共一棵树）。
 *
 * <p>为什么合在一张表：菜单与接口权限两套口径时，线上必然出现「有菜单无接口权限」；
 * 合树后 BUTTON 与 API 共用同一个 {@code perms} 字符串，结构上不可能对不上（设计 2.5）。</p>
 *
 * <p>资源树是全局表（已在忽略清单里），不按租户过滤；租户能用哪些由
 * {@code lx_sys_tenant_resource} 权限池限定，平台专属（{@code scope=P}）只有平台租户可见。</p>
 */
public class Resource {

    public static final Set<String> TYPES = Set.of("DIR", "MENU", "BUTTON", "API");
    public static final Set<String> SCOPES = Set.of("P", "T");

    private final Long id;
    private final Long parentId;
    private final String resourceType;
    private final String scope;
    private final String resourceCode;
    private final String resourceName;
    private final String perms;
    private final String routePath;
    private final String component;
    private final String icon;
    private final int sortNo;
    private final boolean visible;
    private final String httpMethod;
    private final String apiPattern;
    private final String status;

    private Resource(Long id, Long parentId, String resourceType, String scope, String resourceCode,
                     String resourceName, String perms, String routePath, String component, String icon,
                     int sortNo, boolean visible, String httpMethod, String apiPattern, String status) {
        this.id = id;
        this.parentId = parentId;
        this.resourceType = resourceType;
        this.scope = scope;
        this.resourceCode = resourceCode;
        this.resourceName = resourceName;
        this.perms = perms;
        this.routePath = routePath;
        this.component = component;
        this.icon = icon;
        this.sortNo = sortNo;
        this.visible = visible;
        this.httpMethod = httpMethod;
        this.apiPattern = apiPattern;
        this.status = status;
    }

    public static Resource create(Long id, Long parentId, String resourceType, String scope,
                                  String resourceCode, String resourceName, String perms,
                                  String routePath, String component, String icon, Integer sortNo,
                                  Boolean visible, String httpMethod, String apiPattern) {
        validateType(resourceType);
        validateScope(scope);
        validateCode(resourceCode);
        validateName(resourceName);
        if (parentId == null || parentId < 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "parentId 不能为空");
        }
        if ("API".equalsIgnoreCase(resourceType) && (httpMethod == null || apiPattern == null || apiPattern.isBlank())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "API 资源必须指定 httpMethod 与 apiPattern");
        }
        return new Resource(id, parentId, resourceType.toUpperCase(), scope.toUpperCase(), resourceCode,
            resourceName, blankToNull(perms), routePath, component, icon,
            sortNo == null ? 0 : sortNo, visible == null || visible, httpMethod, apiPattern,
            LxConstants.STATUS_ACTIVE);
    }

    /**
     * 从持久化层重建：不做业务校验
     */
    public static Resource restore(Long id, Long parentId, String resourceType, String scope,
                                   String resourceCode, String resourceName, String perms,
                                   String routePath, String component, String icon, int sortNo,
                                   boolean visible, String httpMethod, String apiPattern, String status) {
        return new Resource(id, parentId, resourceType, scope, resourceCode, resourceName, perms,
            routePath, component, icon, sortNo, visible, httpMethod, apiPattern, status);
    }

    private static void validateType(String type) {
        if (type == null || !TYPES.contains(type.trim().toUpperCase())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "资源类型只能是 DIR / MENU / BUTTON / API");
        }
    }

    private static void validateScope(String scope) {
        if (scope == null || !SCOPES.contains(scope.trim().toUpperCase())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "资源范围只能是 P（平台专属）或 T（租户可用）");
        }
    }

    private static void validateCode(String code) {
        if (code == null || !code.matches("^[a-z][a-z0-9:_-]{1,127}$")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                "资源编码必须是小写字母开头、仅含小写字母/数字/冒号/下划线/中划线，长度 2~128");
        }
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank() || name.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "资源名称不能为空且不超过 128 字符");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 修改节点：编码与类型不可变（生成器与权限标识都引用它）
     */
    public Resource update(String resourceName, String perms, String routePath, String component,
                           String icon, Integer sortNo, Boolean visible, String httpMethod,
                           String apiPattern, String status) {
        validateName(resourceName);
        String targetStatus = status == null ? this.status : status.trim().toUpperCase();
        if (!LxConstants.STATUS_ACTIVE.equals(targetStatus) && !LxConstants.STATUS_DISABLED.equals(targetStatus)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
        }
        return new Resource(id, parentId, resourceType, scope, resourceCode, resourceName,
            blankToNull(perms), routePath, component, icon,
            sortNo == null ? this.sortNo : sortNo, visible == null ? this.visible : visible,
            httpMethod, apiPattern, targetStatus);
    }

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equals(status);
    }

    /**
     * 平台专属资源对企业租户不可见
     */
    public boolean platformOnly() {
        return "P".equals(scope);
    }

    public boolean isDir() {
        return "DIR".equals(resourceType);
    }

    public boolean isMenu() {
        return "MENU".equals(resourceType);
    }

    public Long getId() {
        return id;
    }

    public Long getParentId() {
        return parentId;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getScope() {
        return scope;
    }

    public String getResourceCode() {
        return resourceCode;
    }

    public String getResourceName() {
        return resourceName;
    }

    public String getPerms() {
        return perms;
    }

    public String getRoutePath() {
        return routePath;
    }

    public String getComponent() {
        return component;
    }

    public String getIcon() {
        return icon;
    }

    public int getSortNo() {
        return sortNo;
    }

    public boolean isVisible() {
        return visible;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public String getApiPattern() {
        return apiPattern;
    }

    public String getStatus() {
        return status;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Resource resource && Objects.equals(id, resource.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}
