package com.lucidx.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * LucidX 系统服务：租户 / 用户 / 角色 / 资源四大域的承载者（:8082）。
 *
 * <p>当前是 S1-6 的最小可启动壳，用于验证 JDK 21 + Spring Boot 3.5.16 + Nacos 3.2.4
 * 的组合能正常启动并拉到远端配置；COLA 四层与业务域在 S3 补齐。</p>
 */
@EnableDiscoveryClient
@SpringBootApplication
public class LxSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(LxSystemApplication.class, args);
    }
}
