package com.lucidx.auth.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 授权服务配置，前缀 {@code lucidx.auth}。
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.auth")
public class LxAuthProperties {

	/**
	 * 令牌签发者（issuer）。显式配置：反代/网关下不能依赖从请求 Host 推断
	 */
	@NotBlank
	private String issuer = "http://127.0.0.1:8081";

	/**
	 * 调用 system 内部契约的共享令牌（X-Lx-Internal-Token）
	 */
	private @Nullable String internalToken;
	private @Nullable String jwkFile;
	private @Nullable String activeKid;
	private boolean passwordGrantEnabled;

	/**
	 * 注册客户端（v0.1 用配置装配内存仓库；后续可换 JDBC 仓库而保持同一构建方式）。
	 * key 仅用于日志与 bean 装配，业务标识用 {@code clientId}。
	 */
	@Valid
	private Map<String, Client> clients = Map.of();

	public @Nullable String getJwkFile() {
		return this.jwkFile;
	}

	public void setJwkFile(@Nullable String value) {
		this.jwkFile = value;
	}

	public @Nullable String getActiveKid() {
		return this.activeKid;
	}

	public void setActiveKid(@Nullable String value) {
		this.activeKid = value;
	}

	public boolean isPasswordGrantEnabled() {
		return this.passwordGrantEnabled;
	}

	public void setPasswordGrantEnabled(boolean value) {
		this.passwordGrantEnabled = value;
	}

	public String getIssuer() {
		return this.issuer;
	}

	public void setIssuer(String issuer) {
		this.issuer = issuer;
	}

	public @Nullable String getInternalToken() {
		return this.internalToken;
	}

	public void setInternalToken(@Nullable String internalToken) {
		this.internalToken = internalToken;
	}

	public Map<String, Client> getClients() {
		return this.clients;
	}

	public void setClients(@Nullable Map<String, Client> clients) {
		this.clients = clients == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(clients));
	}

	/**
	 * 单个客户端配置
	 */
	public static class Client {

		@NotBlank
		private String clientId;

		/**
		 * 未带 {id} 前缀的密钥会用 PasswordEncoder 编码后存储
		 */
		private String clientSecret;

		/**
		 * 支持：authorization_code / refresh_token / client_credentials / password
		 */
		@NotEmpty
		private List<@NotBlank String> grantTypes = List.of();

		private List<String> redirectUris = List.of();

		private List<String> postLogoutRedirectUris = List.of();

		private List<String> scopes = List.of();

		/**
		 * 授权码流是否强制 PKCE；默认开启
		 */
		private boolean requireProofKey = true;

		public String getClientId() {
			return this.clientId;
		}

		public void setClientId(String clientId) {
			this.clientId = clientId;
		}

		public String getClientSecret() {
			return this.clientSecret;
		}

		public void setClientSecret(String clientSecret) {
			this.clientSecret = clientSecret;
		}

		public List<String> getGrantTypes() {
			return this.grantTypes;
		}

		public void setGrantTypes(@Nullable List<String> grantTypes) {
			this.grantTypes = grantTypes == null ? List.of() : List.copyOf(grantTypes);
		}

		public List<String> getRedirectUris() {
			return this.redirectUris;
		}

		public void setRedirectUris(@Nullable List<String> redirectUris) {
			this.redirectUris = redirectUris == null ? List.of() : List.copyOf(redirectUris);
		}

		public List<String> getPostLogoutRedirectUris() {
			return this.postLogoutRedirectUris;
		}

		public void setPostLogoutRedirectUris(@Nullable List<String> postLogoutRedirectUris) {
			this.postLogoutRedirectUris = postLogoutRedirectUris == null
				? List.of() : List.copyOf(postLogoutRedirectUris);
		}

		public List<String> getScopes() {
			return this.scopes;
		}

		public void setScopes(@Nullable List<String> scopes) {
			this.scopes = scopes == null ? List.of() : List.copyOf(scopes);
		}

		public boolean isRequireProofKey() {
			return this.requireProofKey;
		}

		public void setRequireProofKey(boolean requireProofKey) {
			this.requireProofKey = requireProofKey;
		}
	}
}
