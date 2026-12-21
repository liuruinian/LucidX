package com.lucidx.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 授权服务配置，前缀 {@code lucidx.auth}。
 */
@ConfigurationProperties(prefix = "lucidx.auth")
public class LxAuthProperties {

    /**
     * 令牌签发者（issuer）。显式配置：反代/网关下不能依赖从请求 Host 推断
     */
    private String issuer = "http://127.0.0.1:8081";

    /**
     * 调用 system 内部契约的共享令牌（X-Lx-Internal-Token）
     */
    private String internalToken;
    private String jwkFile;
    private String activeKid;
    private boolean passwordGrantEnabled;

    public String getJwkFile() {
        return jwkFile;
    }

    public void setJwkFile(String value) {
        jwkFile = value;
    }

    public String getActiveKid() {
        return activeKid;
    }

    public void setActiveKid(String value) {
        activeKid = value;
    }

    public boolean isPasswordGrantEnabled() {
        return passwordGrantEnabled;
    }

    public void setPasswordGrantEnabled(boolean value) {
        passwordGrantEnabled = value;
    }

    /**
     * 注册客户端（v0.1 用配置装配内存仓库；后续可换 JDBC 仓库而保持同一构建方式）。
     * key 仅用于日志与 bean 装配，业务标识用 {@code clientId}。
     */
    private Map<String, Client> clients = new LinkedHashMap<>();

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String internalToken) {
        this.internalToken = internalToken;
    }

    public Map<String, Client> getClients() {
        return clients;
    }

    public void setClients(Map<String, Client> clients) {
        this.clients = clients == null ? new LinkedHashMap<>() : clients;
    }

    /**
     * 单个客户端配置
     */
    public static class Client {

        private String clientId;

        /**
         * 未带 {id} 前缀的密钥会用 PasswordEncoder 编码后存储
         */
        private String clientSecret;

        /**
         * 支持：authorization_code / refresh_token / client_credentials / password
         */
        private List<String> grantTypes = new ArrayList<>();

        private List<String> redirectUris = new ArrayList<>();

        private List<String> postLogoutRedirectUris = new ArrayList<>();

        private List<String> scopes = new ArrayList<>();

        /**
         * 授权码流是否强制 PKCE；默认开启
         */
        private boolean requireProofKey = true;

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public List<String> getGrantTypes() {
            return grantTypes;
        }

        public void setGrantTypes(List<String> grantTypes) {
            this.grantTypes = grantTypes == null ? new ArrayList<>() : grantTypes;
        }

        public List<String> getRedirectUris() {
            return redirectUris;
        }

        public void setRedirectUris(List<String> redirectUris) {
            this.redirectUris = redirectUris == null ? new ArrayList<>() : redirectUris;
        }

        public List<String> getPostLogoutRedirectUris() {
            return postLogoutRedirectUris;
        }

        public void setPostLogoutRedirectUris(List<String> postLogoutRedirectUris) {
            this.postLogoutRedirectUris = postLogoutRedirectUris == null ? new ArrayList<>() : postLogoutRedirectUris;
        }

        public List<String> getScopes() {
            return scopes;
        }

        public void setScopes(List<String> scopes) {
            this.scopes = scopes == null ? new ArrayList<>() : scopes;
        }

        public boolean isRequireProofKey() {
            return requireProofKey;
        }

        public void setRequireProofKey(boolean requireProofKey) {
            this.requireProofKey = requireProofKey;
        }
    }
}
