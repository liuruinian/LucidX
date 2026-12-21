package com.lucidx.auth.config;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.util.JSONObjectUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

import com.lucidx.auth.LxAuthApplication;
import com.lucidx.test.support.container.LxRedisCluster;

import static org.assertj.core.api.Assertions.assertThat;

/** Actual token and JWKS endpoints in independent production-profile application contexts. */
class AuthKeyRotationIntegrationTest {
    @TempDir
    Path dir;

    private final String clientSecret = UUID.randomUUID().toString();
    private final String internal = UUID.randomUUID().toString();

    @Test
    void sharedRedisClientAndPublishedKeysSurviveRestartAndRotation() throws Exception {
        var initial = JwkKeySourceTest.key("initial");
        Path file = Files.writeString(dir.resolve("shared.json"), initial.toJSONString());
        var clientBuilder = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5));

        try (HttpClient client = clientBuilder.build();
             var first = boot(file, "initial")) {
            var token = issue(client, first);
            try (var second = boot(file, "initial")) {
                crossVerify(client, second, token, "initial");
                crossVerify(client, first, issue(client, second), "initial");
            }
            try (var restarted = boot(file, "initial")) {
                crossVerify(client, restarted, token, "initial");
            }
            Files.writeString(file, new JWKSet(List.of(initial.toPublicJWK(), JwkKeySourceTest.key("current")))
                .toString(false));
            try (var rotated = boot(file, "current")) {
                crossVerify(client, rotated, token, "initial");
                crossVerify(client, rotated, issue(client, rotated), "current");
            }
        }
    }

    private ConfigurableApplicationContext boot(Path file, String kid) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("spring.data.redis.cluster.nodes", LxRedisCluster.address());
        settings.put("lucidx.smoke.marker", "lucidx-auth.yaml@LUCIDX");
        settings.put("lucidx.audit.durability-confirmed", "true");
        settings.put("lucidx.audit.base-url", "http://127.0.0.1:1");
        settings.put("lucidx.auth.issuer", "https://auth.example.org");
        settings.put("lucidx.auth.jwk-file", file.toString());
        settings.put("lucidx.auth.active-kid", kid);
        settings.put("lucidx.auth.internal-token", internal);
        settings.put("lucidx.audit.internal-token", internal);
        for (String id : List.of("web", "service", "bff")) {
            String client = "lucidx.auth.clients." + id;
            settings.put(client + ".client-secret", id.equals("service") ? clientSecret : UUID.randomUUID().toString());
            if (!id.equals("service")) {
                settings.put(client + ".redirect-uris", "https://app.example.org/" + id + "/callback");
                settings.put(client + ".post-logout-redirect-uris", "https://app.example.org/");
            }
        }
        return new SpringApplicationBuilder(LxAuthApplication.class).profiles("prod")
            .initializers(ctx -> ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("fixture", settings)))
            .run("--server.port=0", "--server.address=127.0.0.1", "--spring.cloud.nacos.config.enabled=false",
                "--spring.cloud.nacos.discovery.enabled=false", "--spring.cloud.nacos.server-addr=127.0.0.1:1",
                "--spring.cloud.nacos.config.group=LUCIDX", "--spring.main.banner-mode=off");
    }

    private String endpoint(ConfigurableApplicationContext service, String path) {
        return "http://127.0.0.1:" + service.getEnvironment().getRequiredProperty("local.server.port") + path;
    }

    private String issue(HttpClient client, ConfigurableApplicationContext service) throws Exception {
        String basic = Base64.getEncoder().encodeToString(("lucidx-service:" + clientSecret)
            .getBytes(StandardCharsets.US_ASCII));
        var request = HttpRequest.newBuilder(URI.create(endpoint(service, "/oauth2/token")))
            .header("Authorization", "Basic " + basic).header("Content-Type", "application/x-www-form-urlencoded")
            .timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(
                "grant_type=client_credentials&scope=api")).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return (String) JSONObjectUtils.parse(response.body()).get("access_token");
    }

    private void crossVerify(HttpClient client, ConfigurableApplicationContext service, String token, String kid)
            throws Exception {
        String uri = endpoint(service, "/oauth2/jwks");
        var request = HttpRequest.newBuilder(URI.create(uri)).timeout(Duration.ofSeconds(10)).GET().build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        var keys = JWKSet.parse(response.body()).getKeys();
        assertThat(keys).noneMatch(JWK::isPrivate).extracting(JWK::getKeyID).contains(kid);
        JwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(uri).build();
        assertThat(decoder.decode(token).getHeaders()).containsEntry("kid", kid);
        var auth = service.getBean(OAuth2AuthorizationService.class)
            .findByToken(token, OAuth2TokenType.ACCESS_TOKEN);
        assertThat(auth).isNotNull();
        assertThat(auth.getRegisteredClientId()).isEqualTo("lucidx-service");
    }
}
