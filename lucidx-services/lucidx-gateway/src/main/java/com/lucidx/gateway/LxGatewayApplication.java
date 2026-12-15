package com.lucidx.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * LucidX 统一入口（:8080，WebFlux）。
 *
 * <p>职责：路由转发、JWT 验签（快速失败，不必把非法令牌打到后端）、黑名单校验、
 * 伪造头净化（starter）、按租户限流（SCG RequestRateLimiter）。业务鉴权仍由下游服务
 * 按 JWT claims 执行——网关只做粗粒度拦截，不替代资源服务器的 {@code @PreAuthorize}。</p>
 */
@SpringBootApplication
@EnableDiscoveryClient
@ConfigurationPropertiesScan
public class LxGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(LxGatewayApplication.class, args);
    }
}
