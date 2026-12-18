package com.lucidx.auth.config;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.auth.password.LxPasswordGrantAuthenticationConverter;
import com.lucidx.auth.password.LxPasswordGrantAuthenticationProvider;
import com.lucidx.auth.password.LxPasswordGrantAuthenticationToken;
import com.lucidx.auth.redis.RedisOAuth2AuthorizationService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.oauth2.server.authorization.config.annotation.web.configurers.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2AuthorizationCodeAuthenticationConverter;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2ClientCredentialsAuthenticationConverter;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2RefreshTokenAuthenticationConverter;
import org.springframework.security.web.authentication.DelegatingAuthenticationConverter;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 授权服务器装配（Spring Authorization Server 1.5.8 / Spring Security 6.5）。
 *
 * <p>两条安全链：</p>
 * <ol>
 *   <li>{@code @Order(1)}：只匹配 SAS 协议端点（/oauth2/token、/oauth2/authorize、/oauth2/jwks...），
 *       密码模式作为自定义 grant 挂在 token 端点；</li>
 *   <li>{@code @Order(2)}：其余请求，表单登录用于授权码流程（用户名格式 {@code 企业编码:用户名}）。</li>
 * </ol>
 *
 * <p>为什么不引 resource-server starter：它会注册一条「全局 JWT 资源服务器链」，
 * 与授权服务器需要的两条链职责冲突；auth 本身就是令牌签发方，不需要资源服务器能力。</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class LxAuthorizationServerConfiguration {

    /**
     * 统一口令编码器：支持 {@code {noop}/{bcrypt} 前缀}（客户端密钥），
     * 并把无前缀的哈希按 BCrypt 处理（user 表里存的就是裸 {@code $2a$} 哈希）。
     */
    @Bean
    public Clock lxAuthClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        DelegatingPasswordEncoder encoder =
                (DelegatingPasswordEncoder) PasswordEncoderFactories.createDelegatingPasswordEncoder();
        encoder.setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());
        return encoder;
    }

    @Bean
    public RegisteredClientRepository registeredClientRepository(LxAuthProperties properties,
                                                                 PasswordEncoder passwordEncoder) {
        List<RegisteredClient> clients = new ArrayList<>();
        properties.getClients().forEach((key, client) -> clients.add(toRegisteredClient(client, passwordEncoder)));
        if (clients.isEmpty()) {
            throw new IllegalStateException("至少需要配置一个 lucidx.auth.clients.* 客户端");
        }
        return new InMemoryRegisteredClientRepository(clients);
    }

    private RegisteredClient toRegisteredClient(LxAuthProperties.Client client, PasswordEncoder passwordEncoder) {
        String secret = client.getClientSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("客户端 " + client.getClientId() + " 缺少 client-secret");
        }
        if (!secret.startsWith("{")) {
            // 明文密钥在启动时编码，避免配置里出现明文
            secret = passwordEncoder.encode(secret);
        }
        RegisteredClient.Builder builder = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(client.getClientId())
                .clientName(client.getClientId())
                .clientSecret(secret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(client.isRequireProofKey())
                        .requireAuthorizationConsent(false)
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofHours(2))
                        .refreshTokenTimeToLive(Duration.ofDays(7))
                        .build());
        for (String grantType : client.getGrantTypes()) {
            builder.authorizationGrantType(toGrantType(grantType));
        }
        client.getRedirectUris().forEach(builder::redirectUri);
        client.getPostLogoutRedirectUris().forEach(builder::postLogoutRedirectUri);
        client.getScopes().forEach(builder::scope);
        return builder.build();
    }

    private static AuthorizationGrantType toGrantType(String raw) {
        return switch (raw == null ? "" : raw.trim().toLowerCase()) {
            case "authorization_code" -> AuthorizationGrantType.AUTHORIZATION_CODE;
            case "refresh_token" -> AuthorizationGrantType.REFRESH_TOKEN;
            case "client_credentials" -> AuthorizationGrantType.CLIENT_CREDENTIALS;
            case "password" -> LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE;
            default -> throw new IllegalStateException("不支持的授权类型: " + raw);
        };
    }

    /**
     * 签名密钥：启动时生成 RSA 2048（v0.1 dev 形态）。
     *
     * <p>多实例部署必须共享同一对密钥（否则 A 实例签的令牌在 B 的 JWKS 验不过），
     * 到那时把这里换成从密钥库/环境变量加载即可，其余代码不动。</p>
     */
    @Bean
    public JWKSource<SecurityContext> jwkSource() {
        KeyPair keyPair = generateRsaKey();
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keyPair.getPrivate();
        RSAKey rsaKey = new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(UUID.randomUUID().toString())
                .build();
        return new ImmutableJWKSet<>(new JWKSet(rsaKey));
    }

    private static KeyPair generateRsaKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("生成 RSA 密钥失败", e);
        }
    }

    @Bean
    public AuthorizationServerSettings authorizationServerSettings(LxAuthProperties properties) {
        return AuthorizationServerSettings.builder().issuer(properties.getIssuer()).build();
    }

    @Bean
    public JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwkSource);
    }

    @Bean
    public OAuth2TokenGenerator<? extends OAuth2Token> lxTokenGenerator(JWKSource<SecurityContext> jwkSource) {
        JwtEncoder jwtEncoder = new NimbusJwtEncoder(jwkSource);
        JwtGenerator jwtGenerator = new JwtGenerator(jwtEncoder);
        jwtGenerator.setJwtCustomizer(new LxJwtClaimsCustomizer());
        return new DelegatingOAuth2TokenGenerator(jwtGenerator,
                new OAuth2AccessTokenGenerator(), new OAuth2RefreshTokenGenerator());
    }

    @Bean
    public OAuth2AuthorizationService oauth2AuthorizationService(StringRedisTemplate redisTemplate,
                                                                 RegisteredClientRepository registeredClientRepository,
                                                                 com.lucidx.auth.audit.AuthAuditService audit) {
        return new com.lucidx.auth.audit.AuditAuthorizationService(
                new RedisOAuth2AuthorizationService(redisTemplate, registeredClientRepository), audit);
    }

    @Bean
    public OAuth2AuthorizationConsentService oauth2AuthorizationConsentService() {
        // v0.1 客户端 requireAuthorizationConsent=false，不落同意记录；需要时再换 Redis 实现
        return new InMemoryOAuth2AuthorizationConsentService();
    }

    @Bean
    public LxPasswordGrantAuthenticationProvider lxPasswordGrantAuthenticationProvider(
            LxCredentialAuthenticator credentialAuthenticator,
            OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator,
            OAuth2AuthorizationService authorizationService) {
        return new LxPasswordGrantAuthenticationProvider(credentialAuthenticator,
                tokenGenerator, authorizationService);
    }

    @Bean
    public UserDetailsService lxUserDetailsService(RemoteTenantService remoteTenantService,
                                                   RemoteUserService remoteUserService) {
        return new LxUserDetailsService(remoteTenantService, remoteUserService);
    }

    @Bean
    @Order(1)
    public SecurityFilterChain authorizationServerSecurityFilterChain(
            HttpSecurity http,
            RegisteredClientRepository registeredClientRepository,
            OAuth2AuthorizationService authorizationService,
            OAuth2AuthorizationConsentService authorizationConsentService,
            AuthorizationServerSettings authorizationServerSettings,
            OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator,
            LxPasswordGrantAuthenticationProvider passwordGrantAuthenticationProvider) throws Exception {
        OAuth2AuthorizationServerConfigurer authorizationServer =
                OAuth2AuthorizationServerConfigurer.authorizationServer();

        http
                .securityMatcher(authorizationServer.getEndpointsMatcher())
                .with(authorizationServer, configurer -> configurer
                        .registeredClientRepository(registeredClientRepository)
                        .authorizationService(authorizationService)
                        .authorizationConsentService(authorizationConsentService)
                        .authorizationServerSettings(authorizationServerSettings)
                        .tokenGenerator(tokenGenerator)
                        .tokenEndpoint(tokenEndpoint -> tokenEndpoint
                                .accessTokenRequestConverter(new DelegatingAuthenticationConverter(java.util.List.of(
                                        new OAuth2AuthorizationCodeAuthenticationConverter(),
                                        new OAuth2RefreshTokenAuthenticationConverter(),
                                        new OAuth2ClientCredentialsAuthenticationConverter(),
                                        new LxPasswordGrantAuthenticationConverter())))
                                .authenticationProvider(passwordGrantAuthenticationProvider)))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                .csrf(csrf -> csrf.ignoringRequestMatchers(authorizationServer.getEndpointsMatcher()))
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new LoginUrlAuthenticationEntryPoint("/login"),
                        new MediaTypeRequestMatcher(MediaType.TEXT_HTML)));
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain defaultSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/error", "/internal/bff/**").permitAll()
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.ignoringRequestMatchers(new AntPathRequestMatcher("/internal/bff/**")))
                .formLogin(Customizer.withDefaults());
        return http.build();
    }
}
