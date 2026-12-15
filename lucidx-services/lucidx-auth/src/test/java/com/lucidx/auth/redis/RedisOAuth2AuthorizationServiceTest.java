package com.lucidx.auth.redis;

import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redis 授权记录存储：真实 Redis 容器 + 真实 Jackson 序列化。
 *
 * <p>重点验证自定义属性（principal 与 lx_claims）能完整往返——刷新令牌时要靠它们重建 claims，
 * 序列化丢字段意味着刷新后的令牌变成"无权限空壳"。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Redis 授权记录存储")
class RedisOAuth2AuthorizationServiceTest {

    private static LettuceConnectionFactory connectionFactory;
    private static InMemoryRegisteredClientRepository registeredClientRepository;
    private static RedisOAuth2AuthorizationService service;

    @BeforeAll
    static void startRedis() {
        LxRedisContainer.get();
        connectionFactory = new LettuceConnectionFactory(LxRedisContainer.host(), LxRedisContainer.port());
        connectionFactory.afterPropertiesSet();
        StringRedisTemplate template = new StringRedisTemplate(connectionFactory);
        template.afterPropertiesSet();
        RegisteredClient client = RegisteredClient.withId("client-1")
                .clientId("lucidx-web")
                .clientSecret("{noop}secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(new AuthorizationGrantType("password"))
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .scope("api")
                .build();
        registeredClientRepository = new InMemoryRegisteredClientRepository(client);
        service = new RedisOAuth2AuthorizationService(template, registeredClientRepository);
    }

    @AfterAll
    static void stopRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    @DisplayName("保存后可按 id、access_token、refresh_token 三种方式取回，属性不丢")
    void shouldRoundTripByAllLookups() {
        RegisteredClient client = RegisteredClient.withId("client-1")
                .clientId("lucidx-web")
                .clientSecret("{noop}secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(new AuthorizationGrantType("password"))
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .scope("api")
                .build();
        Instant now = Instant.now();
        String accessValue = "access-" + UUID.randomUUID();
        String refreshValue = "refresh-" + UUID.randomUUID();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                accessValue, now, now.plus(Duration.ofHours(2)), Set.of(OAuth2TokenFormat.SELF_CONTAINED.getValue()));
        OAuth2RefreshToken refreshToken = new OAuth2RefreshToken(refreshValue, now, now.plus(Duration.ofDays(7)));

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("tenant_id", 1L);
        claims.put("tenant_code", "acme");
        claims.put("isolation", "ROW");
        claims.put("permissions", List.of("system:user:list"));
        claims.put("roles", List.of("ROLE_OPS"));
        claims.put("tsv", 3L);
        Authentication principal = new UsernamePasswordAuthenticationToken("1001", null, List.of());

        OAuth2Authorization authorization = OAuth2Authorization.withRegisteredClient(client)
                .id(UUID.randomUUID().toString())
                .principalName("1001")
                .authorizationGrantType(new AuthorizationGrantType("password"))
                .authorizedScopes(Set.of("api"))
                .attribute(Authentication.class.getName(), principal)
                .attribute("lx_claims", claims)
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();

        service.save(authorization);

        OAuth2Authorization byId = service.findById(authorization.getId());
        assertThat(byId).isNotNull();
        assertThat(byId.getId()).isEqualTo(authorization.getId());
        assertThat(byId.getRegisteredClientId()).isEqualTo("client-1");
        assertThat(byId.getPrincipalName()).isEqualTo("1001");
        assertThat((Object) byId.getAttribute(Authentication.class.getName()))
                .isInstanceOf(UsernamePasswordAuthenticationToken.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> restoredClaims = (Map<String, Object>) byId.getAttribute("lx_claims");
        assertThat(restoredClaims)
                .containsEntry("tenant_code", "acme")
                .containsEntry("permissions", List.of("system:user:list"))
                .containsEntry("roles", List.of("ROLE_OPS"));
        assertThat(((Number) restoredClaims.get("tsv")).longValue()).isEqualTo(3L);

        assertThat(service.findByToken(accessValue, OAuth2TokenType.ACCESS_TOKEN)).isNotNull();
        assertThat(service.findByToken(refreshValue, OAuth2TokenType.REFRESH_TOKEN)).isNotNull();
        assertThat(service.findByToken("not-exists", OAuth2TokenType.ACCESS_TOKEN)).isNull();

        service.remove(byId);
        assertThat(service.findById(authorization.getId())).isNull();
        assertThat(service.findByToken(accessValue, OAuth2TokenType.ACCESS_TOKEN)).isNull();
        assertThat(service.findByToken(refreshValue, OAuth2TokenType.REFRESH_TOKEN)).isNull();
    }
}
