package com.lucidx.api.system;

import com.lucidx.api.system.fallback.RemotePermissionServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteTenantServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteUserServiceFallbackFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 契约兜底的装配入口：调用方 {@code @Import(SystemApiFallbacks.class)} 一次接全。
 *
 * <p>为什么不加 {@code @Component} 让调用方直接扫：契约模块的包（{@code com.lucidx.api.system}）
 * 不在任何服务的扫描路径下，扫不到时 Feign 会在启动期报「找不到 fallbackFactory」，
 * 错误信息离根因很远。显式 {@code @Import} 让依赖关系一眼可见，也不给本模块引入自动装配语义。</p>
 */
@Configuration(proxyBeanMethods = false)
public class SystemApiFallbacks {

    @Bean
    public com.lucidx.api.system.fallback.RemoteAuditServiceFallbackFactory remoteAuditServiceFallbackFactory() {
        return new com.lucidx.api.system.fallback.RemoteAuditServiceFallbackFactory();
    }

    @Bean
    public com.lucidx.api.system.fallback.RemoteFieldPolicyServiceFallbackFactory remoteFieldPolicyServiceFallbackFactory() {
        return new com.lucidx.api.system.fallback.RemoteFieldPolicyServiceFallbackFactory();
    }

    @Bean
    public com.lucidx.api.system.fallback.RemoteDataScopeServiceFallbackFactory remoteDataScopeServiceFallbackFactory() {
        return new com.lucidx.api.system.fallback.RemoteDataScopeServiceFallbackFactory();
    }

    @Bean
    public RemoteTenantServiceFallbackFactory remoteTenantServiceFallbackFactory() {
        return new RemoteTenantServiceFallbackFactory();
    }

    @Bean
    public RemoteUserServiceFallbackFactory remoteUserServiceFallbackFactory() {
        return new RemoteUserServiceFallbackFactory();
    }

    @Bean
    public RemotePermissionServiceFallbackFactory remotePermissionServiceFallbackFactory() {
        return new RemotePermissionServiceFallbackFactory();
    }
}
