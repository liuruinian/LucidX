package com.lucidx.bff.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@ConfigurationProperties(prefix = "lucidx.bff")
public class LxBffProperties {

    private boolean enabled = true;
    private boolean cookieSecure;
    private String sessionCookieName = "lx_session";
    private Duration idleTimeout = Duration.ofMinutes(30);
    private Duration absoluteTimeout = Duration.ofHours(12);
    private List<String> allowedOrigins = new ArrayList<>();
    private List<String> trustedProxies = new ArrayList<>();

    public void setTrustedProxies(List<String> addresses) {
        trustedProxies = addresses == null ? List.of() : addresses.stream()
            .filter(value -> !value.isBlank()).map(value -> {
                var address = io.netty.util.NetUtil.createInetAddressFromIpAddressString(value.trim());
                if (address == null) {
                    throw new IllegalArgumentException("trusted-proxies 只允许具体 IP 地址");
                }
                return address.getHostAddress();
            }).distinct().toList();
    }
    private Auth auth = new Auth();
    private Gateway gateway = new Gateway();
    private RateLimit rateLimit = new RateLimit();

    @Getter
    @Setter
    public static class Auth {
        private String baseUrl = "lb://lucidx-auth";
        private String jwksUri = "http://127.0.0.1:8081/oauth2/jwks";
        private String clientId = "lucidx-bff";
        private String clientSecret = "";
        private String issuer = "http://127.0.0.1:8081";
        private String redirectUri = "http://localhost:3001/bff/callback";
        private String scope = "openid profile api";
        private String internalToken = "";
    }

    @Getter
    @Setter
    public static class Gateway {
        private String baseUrl = "lb://lucidx-gateway";

        private int maxResponseBytes = 16 * 1024 * 1024;

        public void setMaxResponseBytes(int maxResponseBytes) {
            if (maxResponseBytes < 256 * 1024 || maxResponseBytes > 128 * 1024 * 1024) {
                throw new IllegalArgumentException("BFF 代理响应上限只允许 256 KiB 到 128 MiB");
            }
            this.maxResponseBytes = maxResponseBytes;
        }
    }

    @Getter
    @Setter
    public static class RateLimit {
        private Duration ipWindow = Duration.ofMinutes(5);
        private int ipMaxAttempts = 30;
        private Duration accountWindow = Duration.ofMinutes(5);
        private int accountMaxAttempts = 5;
    }
}
