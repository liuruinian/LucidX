package com.lucidx.api.system;

import com.lucidx.api.system.fallback.RemoteFieldPolicyServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteAuditServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteDataScopeServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemotePermissionServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteTenantServiceFallbackFactory;
import com.lucidx.api.system.fallback.RemoteUserServiceFallbackFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 装配验收：{@code @Import(SystemApiFallbacks.class)} 之后，每个契约都能在容器里找到自己的兜底。
 *
 * <p>这条测试针对的是一个很隐蔽的故障：兜底类存在、{@code @FeignClient} 也引用了它，
 * 但它没被注册成 Bean，于是应用在启动期才报「No fallbackFactory instance found」。</p>
 */
@DisplayName("契约兜底装配")
class SystemApiFallbacksTest {

    private static final List<Class<?>> CONTRACTS = List.of(
            RemoteTenantService.class, RemoteUserService.class, RemotePermissionService.class,
            RemoteDataScopeService.class, RemoteFieldPolicyService.class, RemoteAuditService.class);

    @Test
    @DisplayName("六个兜底工厂都能被容器创建")
    void shouldRegisterAllFallbackFactories() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(SystemApiFallbacks.class)) {
            assertThat(context.getBeansOfType(FallbackFactory.class))
                    .hasSize(6)
                    .containsKeys("remoteTenantServiceFallbackFactory",
                            "remoteUserServiceFallbackFactory",
                            "remotePermissionServiceFallbackFactory", "remoteDataScopeServiceFallbackFactory",
                            "remoteFieldPolicyServiceFallbackFactory", "remoteAuditServiceFallbackFactory");
        }
    }

    @Test
    @DisplayName("每个契约声明的 fallbackFactory 都能从容器取到实例")
    void everyContractFallbackShouldBeResolvable() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(SystemApiFallbacks.class)) {
            CONTRACTS.forEach(contract -> {
                Class<?> factoryType = contract.getAnnotation(FeignClient.class).fallbackFactory();
                assertThat(factoryType).isIn(RemoteTenantServiceFallbackFactory.class,
                        RemoteUserServiceFallbackFactory.class, RemotePermissionServiceFallbackFactory.class,
                        RemoteDataScopeServiceFallbackFactory.class, RemoteFieldPolicyServiceFallbackFactory.class,
                        RemoteAuditServiceFallbackFactory.class);
                assertThat((Object) context.getBean(factoryType))
                        .as("%s 声明的兜底未注册为 Bean", contract.getSimpleName())
                        .isNotNull();
            });
        }
    }
}
