package com.lucidx.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * LucidX 系统服务：租户 / 用户 / 角色 / 资源四大域的承载者（:8082）。
 *
 * <p>运行 COLA 业务切片、统一权限解析与 Flyway 迁移。</p>
 */
@EnableDiscoveryClient
@EnableMethodSecurity
@SpringBootApplication
public class LxSystemApplication {
    public static void main(String[] args) {
        SpringApplication.run(LxSystemApplication.class, args);
    }
}
