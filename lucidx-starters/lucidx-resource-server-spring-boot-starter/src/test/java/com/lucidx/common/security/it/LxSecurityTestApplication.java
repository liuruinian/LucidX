package com.lucidx.common.security.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 端到端测试用的最小应用：真实 SecurityFilterChain + 真实 JWT 转换器 + 真实租户过滤器，
 * 只把「验签」替换成按 token 字符串返回固定 claims 的解码器。
 *
 * <p>不用 {@code @SpringBootApplication}：R5 约定只有 {@code lucidx-services/*} 能持有启动类。</p>
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@EnableMethodSecurity
class LxSecurityTestApplication {

    @Bean
    ObjectMapper objectMapper() {
        return new ObjectMapper();
    }

    private static Jwt jwt(String token, Map<String, Object> claims) {
        return Jwt.withTokenValue(token)
            .header("alg", "none")
            .subject("alice")
            .claims(existing -> existing.putAll(claims))
            .build();
    }

    @Bean
    JwtDecoder stubJwtDecoder() {
        return token -> switch (token) {
            case "admin-token" -> jwt(token, Map.of(
                "tenant_id", 1L,
                "tenant_code", "tenant-a",
                "permissions", List.of("system:user:create"),
                "roles", List.of("ROLE_ADMIN")));
            case "viewer-token" -> jwt(token, Map.of(
                "tenant_id", 2L,
                "tenant_code", "tenant-b",
                "permissions", List.of("system:user:list"),
                "roles", List.of("USER")));
            case "platform-token" -> jwt(token, Map.of(
                "tenant_id", 9L,
                "tenant_code", "platform",
                "roles", List.of("ROLE_ADMIN")));
            default -> throw new BadJwtException("invalid token");
        };
    }

    /**
     * 嵌套静态 {@code @RestController} 会被外部配置类自动注册为 Bean，
     * 不要再写一个 {@code @Bean} 方法，否则同一个映射会被注册两次（Ambiguous mapping）。
     */
    @RestController
    static class DemoSecuredController {

        @GetMapping("/demo/public")
        String publicEndpoint() {
            return "public";
        }

        @GetMapping("/demo/me")
        String me() {
            LxTenant tenant = TenantContextHolder.require();
            return tenant.tenantCode() + ":" + tenant.platformWide();
        }

        @PostMapping("/demo/create")
        @PreAuthorize("hasAuthority('system:user:create')")
        String create() {
            return "created";
        }

        @GetMapping("/demo/admin")
        @PreAuthorize("hasRole('ADMIN')")
        String admin() {
            return "admin";
        }
    }
}
