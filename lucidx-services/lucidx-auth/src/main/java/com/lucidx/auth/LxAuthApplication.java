package com.lucidx.auth;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.SystemApiFallbacks;
import com.lucidx.auth.config.LxAuthProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;

/**
 * LucidX 授权服务（:8081）。
 *
 * <p>职责边界：只负责「验明身份 → 签发令牌 → 管理授权记录」，不碰业务库。
 * 用户、租户、权限全部通过 {@code lucidx-api-system} 内部契约从 system 获取。</p>
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(clients = {RemoteTenantService.class, RemoteUserService.class, RemotePermissionService.class})
@Import(SystemApiFallbacks.class)
@EnableConfigurationProperties({LxAuthProperties.class, com.lucidx.auth.bff.OidcProperties.class})
public class LxAuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(LxAuthApplication.class, args);
    }
}
