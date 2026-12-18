package com.lucidx.system.infrastructure.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 内部接口鉴权配置，前缀 {@code lucidx.system.internal}。
 *
 * <p>{@code token} 没有默认值：留空即拒绝一切内部调用。给一个"开发默认令牌"会让
 * 生产漏配配置时内部接口直接对外敞开，这是不可接受的默认值。</p>
 */
@ConfigurationProperties(prefix = "lucidx.system.internal")
public class InternalApiProperties {

    /**
     * 开关：仅集成测试可关闭；关闭意味着 /internal/** 无鉴权
     */
    private boolean enabled = true;

    /**
     * 共享令牌，由部署环境注入（INTERNAL_API_TOKEN）
     */
    private String token;

    /**
     * 需要鉴权的路径前缀
     */
    private String pathPrefix = "/internal/";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getPathPrefix() {
        return pathPrefix;
    }

    public void setPathPrefix(String pathPrefix) {
        this.pathPrefix = pathPrefix;
    }
}
