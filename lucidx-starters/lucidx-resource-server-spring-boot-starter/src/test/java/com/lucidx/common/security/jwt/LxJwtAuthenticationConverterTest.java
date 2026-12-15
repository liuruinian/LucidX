package com.lucidx.common.security.jwt;

import com.lucidx.common.security.property.LxSecurityProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("JWT 权限映射")
class LxJwtAuthenticationConverterTest {

    private final LxJwtAuthenticationConverter converter =
            new LxJwtAuthenticationConverter(new LxSecurityProperties());

    @Test
    @DisplayName("permissions 原样成为 authorities，不加任何前缀")
    void permissionsShouldBeGrantedVerbatim() {
        JwtAuthenticationToken authentication = converter.convert(jwt(Map.of(
                "permissions", List.of("system:user:create", "system:role:update"))));

        assertThat(authorities(authentication))
                .containsExactlyInAnyOrder("system:user:create", "system:role:update");
    }

    @Test
    @DisplayName("roles 自动补 ROLE_ 前缀，已有前缀的不重复加")
    void rolesShouldBePrefixedOnce() {
        JwtAuthenticationToken authentication = converter.convert(jwt(Map.of(
                "roles", List.of("ADMIN", "ROLE_AUDITOR"))));

        assertThat(authorities(authentication))
                .containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_AUDITOR");
    }

    @Test
    @DisplayName("permissions 与 roles 合并，空值被忽略")
    void shouldMergePermissionsAndRolesIgnoringBlanks() {
        JwtAuthenticationToken authentication = converter.convert(jwt(Map.of(
                "permissions", List.of("demo:order:list", "  "),
                "roles", List.of("USER"))));

        assertThat(authorities(authentication))
                .containsExactlyInAnyOrder("demo:order:list", "ROLE_USER");
    }

    @Test
    @DisplayName("缺少 claims 时无权限但认证仍然成立（principal 为 sub）")
    void missingClaimsShouldStillAuthenticate() {
        JwtAuthenticationToken authentication = converter.convert(jwt(Map.of()));

        assertThat(authorities(authentication)).isEmpty();
        assertThat(authentication.getName()).isEqualTo("alice");
    }

    private List<String> authorities(JwtAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());
    }

    private Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("alice")
                .claims(existing -> existing.putAll(claims))
                .build();
    }
}
