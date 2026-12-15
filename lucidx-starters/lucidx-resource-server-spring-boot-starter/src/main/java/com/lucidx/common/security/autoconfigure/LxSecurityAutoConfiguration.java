package com.lucidx.common.security.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.security.handler.LxJsonAccessDeniedHandler;
import com.lucidx.common.security.handler.LxJsonAuthenticationEntryPoint;
import com.lucidx.common.security.jwt.LxJwtAuthenticationConverter;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.security.tenant.ClaimBasedTenantResolver;
import com.lucidx.common.security.tenant.LxTenantResolver;
import com.lucidx.common.security.tenant.TenantContextFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.List;

/**
 * 资源服务器自动装配。
 *
 * <p>只做三件事：JWT 验签后的权限映射、租户上下文构建、401/403 的统一响应体。
 * 缓存、黑名单、动态路由都在网关层，这里不重复。</p>
 *
 * <p>为什么自带 {@code @EnableWebSecurity}：安全链 Bean 需要 {@code HttpSecurity}，而它由
 * {@code @EnableWebSecurity} 导入的配置提供。反向依赖 Boot 的自动配置顺序（或加
 * {@code @ConditionalOnBean(HttpSecurity)}）会让链在部分环境静默不装配。</p>
 *
 * <p>为什么 {@code before = SecurityAutoConfiguration.class}：Boot 的默认安全链带
 * {@code @ConditionalOnDefaultWebSecurity}，只要先注册了自定义链就会退让；顺序颠倒时
 * 默认链反而会抢先注册，结果是我们的链被 {@code @ConditionalOnMissingBean} 挡掉，
 * 表现为「未认证返回空 body、permissions 映射不生效」——难排查且静默。</p>
 */
@AutoConfiguration(before = SecurityAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({SecurityFilterChain.class, Jwt.class})
@ConditionalOnProperty(prefix = "lucidx.security", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxSecurityProperties.class)
@EnableWebSecurity
public class LxSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LxJwtAuthenticationConverter lxJwtAuthenticationConverter(LxSecurityProperties properties) {
        return new LxJwtAuthenticationConverter(properties);
    }

    @Bean
    @ConditionalOnMissingBean(LxTenantResolver.class)
    public LxTenantResolver lxClaimBasedTenantResolver(LxSecurityProperties properties) {
        return new ClaimBasedTenantResolver(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public TenantContextFilter lxTenantContextFilter(LxTenantResolver tenantResolver, LxSecurityProperties properties) {
        return new TenantContextFilter(tenantResolver, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public LxJsonAuthenticationEntryPoint lxJsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        return new LxJsonAuthenticationEntryPoint(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public LxJsonAccessDeniedHandler lxJsonAccessDeniedHandler(ObjectMapper objectMapper) {
        return new LxJsonAccessDeniedHandler(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityFilterChain lxSecurityFilterChain(HttpSecurity http,
                                                     LxSecurityProperties properties,
                                                     LxJwtAuthenticationConverter jwtAuthenticationConverter,
                                                     LxJsonAuthenticationEntryPoint authenticationEntryPoint,
                                                     LxJsonAccessDeniedHandler accessDeniedHandler) throws Exception {
        List<String> permitAll = List.copyOf(properties.getPermitAll());
        List<RequestMatcher> permitAllMatchers = permitAll.stream()
                // 用 AntPathRequestMatcher 而不是 requestMatchers(String)：后者在 classpath 有 Spring MVC
                // 时会改用 MvcRequestMatcher，并要求 mvcHandlerMappingIntrospector 存在，容器里没有就直接启动失败
                .map(pattern -> (RequestMatcher) new AntPathRequestMatcher(pattern))
                .toList();
        http
                .csrf(AbstractHttpConfigurer::disable)
                // 不开 CORS：LucidX 的唯一入口是网关，CORS 统一在网关处理；
                // 服务端再配一次会重复下发 Access-Control-* 头，浏览器直接报跨域错误
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> {
                    permitAllMatchers.forEach(matcher -> authorize.requestMatchers(matcher).permitAll());
                    authorize.anyRequest().authenticated();
                })
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                token -> (JwtAuthenticationToken) jwtAuthenticationConverter.convert(token)))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }
}
