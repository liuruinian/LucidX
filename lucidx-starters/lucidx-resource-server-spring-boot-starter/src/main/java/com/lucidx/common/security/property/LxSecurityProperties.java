package com.lucidx.common.security.property;

import com.lucidx.common.core.constant.LxConstants;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 资源服务器配置，前缀 {@code lucidx.security}。
 *
 * <p>token 的验签参数（jwk-set-uri / issuer-uri）不在这里，走 Spring Boot 标准的
 * {@code spring.security.oauth2.resourceserver.jwt.*}；本类只放「业务口径」。</p>
 */
@ConfigurationProperties(prefix = "lucidx.security")
public class LxSecurityProperties {

    /**
     * 总开关
     */
    private boolean enabled = true;

    /**
     * 免认证路径（Ant 风格），默认只放健康检查与错误页
     */
    private List<String> permitAll = new ArrayList<>(List.of("/actuator/health/**", "/actuator/info", "/error"));

    /**
     * 平台超管代入企业时携带的请求头
     */
    private String tenantHeader = LxConstants.HEADER_TENANT_ID;

    /**
     * permissions 的 claim 名
     */
    private String permissionsClaim = LxConstants.CLAIM_PERMISSIONS;

    /**
     * roles 的 claim 名
     */
    private String rolesClaim = LxConstants.CLAIM_ROLES;

    /**
     * tenant_id 的 claim 名
     */
    private String tenantIdClaim = LxConstants.CLAIM_TENANT_ID;

    /**
     * tenant_code 的 claim 名
     */
    private String tenantCodeClaim = LxConstants.CLAIM_TENANT_CODE;

    /**
     * 隔离模式的 claim 名
     */
    private String isolationClaim = LxConstants.CLAIM_ISOLATION;

    /**
     * 会话版本的 claim 名
     */
    private String sessionVersionClaim = LxConstants.CLAIM_TSV;

    /**
     * 超管代入时真实操作者的 claim 名
     */
    private String actingByClaim = LxConstants.CLAIM_ACTING_BY;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getPermitAll() {
        return permitAll;
    }

    public void setPermitAll(List<String> permitAll) {
        this.permitAll = permitAll == null ? new ArrayList<>() : permitAll;
    }

    public String getTenantHeader() {
        return tenantHeader;
    }

    public void setTenantHeader(String tenantHeader) {
        this.tenantHeader = tenantHeader;
    }

    public String getPermissionsClaim() {
        return permissionsClaim;
    }

    public void setPermissionsClaim(String permissionsClaim) {
        this.permissionsClaim = permissionsClaim;
    }

    public String getRolesClaim() {
        return rolesClaim;
    }

    public void setRolesClaim(String rolesClaim) {
        this.rolesClaim = rolesClaim;
    }

    public String getTenantIdClaim() {
        return tenantIdClaim;
    }

    public void setTenantIdClaim(String tenantIdClaim) {
        this.tenantIdClaim = tenantIdClaim;
    }

    public String getTenantCodeClaim() {
        return tenantCodeClaim;
    }

    public void setTenantCodeClaim(String tenantCodeClaim) {
        this.tenantCodeClaim = tenantCodeClaim;
    }

    public String getIsolationClaim() {
        return isolationClaim;
    }

    public void setIsolationClaim(String isolationClaim) {
        this.isolationClaim = isolationClaim;
    }

    public String getSessionVersionClaim() {
        return sessionVersionClaim;
    }

    public void setSessionVersionClaim(String sessionVersionClaim) {
        this.sessionVersionClaim = sessionVersionClaim;
    }

    public String getActingByClaim() {
        return actingByClaim;
    }

    public void setActingByClaim(String actingByClaim) {
        this.actingByClaim = actingByClaim;
    }
}
