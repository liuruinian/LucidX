package com.lucidx.common.logging.autoconfigure;

import com.lucidx.common.logging.logbook.LxLogbookCondition;
import com.lucidx.common.logging.property.LxLoggingProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.zalando.logbook.Logbook;
import org.zalando.logbook.LogbookCreator;
import org.zalando.logbook.core.HeaderFilters;
import org.zalando.logbook.core.WithoutBodyStrategy;
import org.zalando.logbook.servlet.LogbookFilter;

/**
 * 日志 starter 自动装配：只负责 Logbook 的装配口径。
 *
 * <p>日志格式（traceId / tenantCode 出现在每一行）由随包提供的
 * {@code lucidx-logback-include.xml} 决定——starter 不该强行接管应用的 logback 配置，
 * 那会和业务已有的 appender/滚动策略打架。</p>
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "lucidx.logging", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxLoggingProperties.class)
public class LxLoggingAutoConfiguration {

    /**
     * 与设计 2.2 的过滤器顺序一致：租户上下文（-90）之后，业务之前
     */
    public static final int LOGBOOK_FILTER_ORDER = -80;

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(Logbook.class)
    public Logbook logbook(LxLoggingProperties properties) {
        LxLoggingProperties.Logbook logbookProperties = properties.getLogbook();
        LogbookCreator.Builder builder = Logbook.builder()
            .condition(new LxLogbookCondition(logbookProperties.getExcludePaths()))
            // 认证类头一律不落盘；Cookie 同理
            .headerFilter(HeaderFilters.removeHeaders(
                "Authorization",
                "Cookie",
                "Set-Cookie",
                "X-Lx-Internal-Token",
                "X-Lx-Edge-Token",
                "X-Consumer-Username",
                "X-Credential-Identifier",
                "X-CSRF-Token",
                "Idempotency-Key",
                "Content-Disposition"
            ))
            .headerFilter(HeaderFilters.defaultValue())
            .bodyFilter(new com.lucidx.common.logging.logbook.SensitiveLogbookFilter())
            .queryFilter(new com.lucidx.common.logging.logbook.SensitiveLogbookFilter());
        if (!logbookProperties.isIncludeBody()) {
            // 默认不记 body：登录/改密的请求体里是明文口令，落盘即事故
            builder.strategy(new WithoutBodyStrategy());
        }
        return builder.build();
    }

    /**
     * Servlet 专属装配单独成一个嵌套配置：
     *
     * <p>WebFlux 应用（如网关）的 classpath 上没有 {@code jakarta.servlet.Filter}。
     * 如果把 {@code FilterRegistrationBean<LogbookFilter>} 的 {@code @Bean} 方法直接写在主自动配置类里，
     * 即使方法上标了 {@code @ConditionalOnClass}，Spring 在处理方法签名时仍会尝试加载返回/参数类型，
     * 直接抛 {@code NoClassDefFoundError: jakarta/servlet/Filter}。
     * 把条件提到类级别后，条件不满足时整个嵌套类不会被解析，方法签名也就不会触达。</p>
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(LogbookFilter.class)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "lucidx.logging.logbook", name = "enabled", matchIfMissing = true)
    static class LogbookServletConfiguration {

        @Bean
        @ConditionalOnMissingBean(name = "lxLogbookFilter")
        public FilterRegistrationBean<LogbookFilter> lxLogbookFilter(Logbook logbook) {
            FilterRegistrationBean<LogbookFilter> registration =
                new FilterRegistrationBean<>(new LogbookFilter(logbook));
            registration.setName("lxLogbookFilter");
            registration.setOrder(LOGBOOK_FILTER_ORDER);
            registration.addUrlPatterns("/*");
            registration.setAsyncSupported(true);
            return registration;
        }
    }
}
