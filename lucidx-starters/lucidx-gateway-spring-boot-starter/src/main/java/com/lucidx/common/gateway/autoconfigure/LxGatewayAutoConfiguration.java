package com.lucidx.common.gateway.autoconfigure;

import com.lucidx.common.gateway.filter.LxGrayFilter;
import com.lucidx.common.gateway.filter.LxHeaderSanitizeFilter;
import com.lucidx.common.gateway.property.LxGatewayProperties;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.config.GatewayAutoConfiguration;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.context.annotation.Bean;

/**
 * 网关 starter 自动装配。
 *
 * <p>路由热刷新不在代码里做：SCG 的 {@code RouteRefreshListener} 已监听
 * {@code EnvironmentChangeEvent}，Nacos 配置变更 → 环境刷新 → 发布 {@code RefreshRoutesEvent} →
 * {@code CachingRouteLocator} 重建。本 starter 只补三件 SCG 没有的事：净化、灰度、按租户限流 key。</p>
 *
 * <p><b>必须排在 {@link GatewayAutoConfiguration} 之前</b>：SCG 自己注册了一个
 * {@code principalNameKeyResolver}（带 {@code @ConditionalOnMissingBean}）。
 * 若本 starter 排在后面，它会先注册导致 {@code lxTenantKeyResolver} 被条件挡掉；
 * 此时若限流配置用 SpEL 引用 {@code #{@lxTenantKeyResolver}}，启动会直接报找不到 bean。</p>
 */
@AutoConfiguration(before = GatewayAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnClass({RouteLocator.class, GlobalFilter.class})
@ConditionalOnProperty(prefix = "lucidx.gateway", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxGatewayProperties.class)
public class LxGatewayAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(KeyResolver.class)
    public KeyResolver lxTenantKeyResolver(LxGatewayProperties properties) {
        return new LxTenantKeyResolver(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "lucidx.gateway.sanitize", name = "enabled", matchIfMissing = true)
    public LxHeaderSanitizeFilter lxHeaderSanitizeFilter(LxGatewayProperties properties) {
        return new LxHeaderSanitizeFilter(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "lucidx.gateway.gray", name = "enabled", matchIfMissing = true)
    public LxGrayFilter lxGrayFilter(LxGatewayProperties properties) {
        return new LxGrayFilter(properties);
    }
}
