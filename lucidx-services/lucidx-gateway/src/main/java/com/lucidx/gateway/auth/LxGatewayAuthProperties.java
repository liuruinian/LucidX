package com.lucidx.gateway.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 网关鉴权配置，前缀 {@code lucidx.gateway-auth}。
 */
@ConfigurationProperties(prefix = "lucidx.gateway-auth")
public class LxGatewayAuthProperties {

    /**
     * 免鉴权路径（Ant 风格）：登录/换令牌/健康检查
     */
    private List<String> publicPaths = new ArrayList<>(List.of(
        "/oauth2/**", "/login", "/connect/**", "/bff/**", "/actuator/health/**", "/actuator/info", "/error"));

    /**
     * auth 的 JWKS 地址（内网直连，避免验签走网关造成回环）
     */
    private String jwksUri = "http://127.0.0.1:8081/oauth2/jwks";

    /**
     * 黑名单 key 前缀，实际 key = 前缀 + jti
     */
    private String blacklistKeyPrefix = "lucidx:gateway:blacklist:";

    /**
     * 验签结果本地缓存秒数：短 TTL，撤销依赖黑名单而不是等缓存过期
     */
    private long jwtCacheSeconds = 60;

    private String issuer = "http://127.0.0.1:8081";

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths == null ? new ArrayList<>() : publicPaths;
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public String getBlacklistKeyPrefix() {
        return blacklistKeyPrefix;
    }

    public void setBlacklistKeyPrefix(String blacklistKeyPrefix) {
        this.blacklistKeyPrefix = blacklistKeyPrefix;
    }

    public long getJwtCacheSeconds() {
        return jwtCacheSeconds;
    }

    public void setJwtCacheSeconds(long jwtCacheSeconds) {
        this.jwtCacheSeconds = jwtCacheSeconds;
    }
}
