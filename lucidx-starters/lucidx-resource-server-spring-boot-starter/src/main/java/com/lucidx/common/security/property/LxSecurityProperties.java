package com.lucidx.common.security.property;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import com.lucidx.common.core.constant.LxConstants;
import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 资源服务器配置，前缀 {@code lucidx.security}。
 *
 * <p>token 的验签参数（jwk-set-uri / issuer-uri）不在这里，走 Spring Boot 标准的
 * {@code spring.security.oauth2.resourceserver.jwt.*}；本类只放「业务口径」。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.security")
public class LxSecurityProperties {

	/**
	 * 总开关
	 */
	private boolean enabled = true;

	/**
	 * 免认证路径（Ant 风格），默认只放健康检查与错误页
	 */
	private List<@Pattern(regexp = "/(?![*]{1,2}$).*") String> permitAll = List.of(
		"/actuator/health/**", "/actuator/info", "/error");

	/**
	 * 平台超管代入企业时携带的请求头
	 */
	@NotBlank
	private String tenantHeader = LxConstants.HEADER_TENANT_ID;

	/**
	 * permissions 的 claim 名
	 */
	@NotBlank
	private String permissionsClaim = LxConstants.CLAIM_PERMISSIONS;

	/**
	 * roles 的 claim 名
	 */
	@NotBlank
	private String rolesClaim = LxConstants.CLAIM_ROLES;

	/**
	 * tenant_id 的 claim 名
	 */
	@NotBlank
	private String tenantIdClaim = LxConstants.CLAIM_TENANT_ID;

	/**
	 * tenant_code 的 claim 名
	 */
	@NotBlank
	private String tenantCodeClaim = LxConstants.CLAIM_TENANT_CODE;

	/**
	 * 隔离模式的 claim 名
	 */
	@NotBlank
	private String isolationClaim = LxConstants.CLAIM_ISOLATION;

	/**
	 * 会话版本的 claim 名
	 */
	@NotBlank
	private String sessionVersionClaim = LxConstants.CLAIM_TSV;

	/**
	 * 超管代入时真实操作者的 claim 名
	 */
	@NotBlank
	private String actingByClaim = LxConstants.CLAIM_ACTING_BY;

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public List<String> getPermitAll() {
		return this.permitAll;
	}

	public void setPermitAll(@Nullable List<String> permitAll) {
		this.permitAll = permitAll == null ? List.of() : List.copyOf(permitAll);
	}

	public String getTenantHeader() {
		return this.tenantHeader;
	}

	public void setTenantHeader(String tenantHeader) {
		this.tenantHeader = tenantHeader;
	}

	public String getPermissionsClaim() {
		return this.permissionsClaim;
	}

	public void setPermissionsClaim(String permissionsClaim) {
		this.permissionsClaim = permissionsClaim;
	}

	public String getRolesClaim() {
		return this.rolesClaim;
	}

	public void setRolesClaim(String rolesClaim) {
		this.rolesClaim = rolesClaim;
	}

	public String getTenantIdClaim() {
		return this.tenantIdClaim;
	}

	public void setTenantIdClaim(String tenantIdClaim) {
		this.tenantIdClaim = tenantIdClaim;
	}

	public String getTenantCodeClaim() {
		return this.tenantCodeClaim;
	}

	public void setTenantCodeClaim(String tenantCodeClaim) {
		this.tenantCodeClaim = tenantCodeClaim;
	}

	public String getIsolationClaim() {
		return this.isolationClaim;
	}

	public void setIsolationClaim(String isolationClaim) {
		this.isolationClaim = isolationClaim;
	}

	public String getSessionVersionClaim() {
		return this.sessionVersionClaim;
	}

	public void setSessionVersionClaim(String sessionVersionClaim) {
		this.sessionVersionClaim = sessionVersionClaim;
	}

	public String getActingByClaim() {
		return this.actingByClaim;
	}

	public void setActingByClaim(String actingByClaim) {
		this.actingByClaim = actingByClaim;
	}
}
