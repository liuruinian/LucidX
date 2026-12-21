package com.lucidx.auth.config;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import static org.assertj.core.api.Assertions.*;

class JwkKeySourceTest {
    @TempDir
    Path dir;

    static RSAKey key(String id) throws Exception {
        return new RSAKeyGenerator(2048).keyID(id).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).generate();
    }

    static Jwt sign(JwkKeySource source) {
        var now = Instant.now();
        return source.encoder().encode(JwtEncoderParameters.from(JwtClaimsSet.builder()
            .issuer("https://auth.example.org").subject("123").issuedAt(now).expiresAt(now.plusSeconds(120)).build()));
    }

    @Test
    void operatorToolPreparesRotationWithoutOverwritingAnyActiveFile() throws Exception {
        Path first = dir.resolve("first");
        SigningKeyBundle.create(first, null);
        Path current = first.resolve("active.jwks");
        String saved = Files.readString(current);
        var old = JwkKeySource.load(current.toString(), null, true);
        Path rotation = dir.resolve("second");
        SigningKeyBundle.create(rotation, current);
        var prepared = JwkKeySource.load(rotation.resolve("prepare.jwks").toString(), null, true);
        var next = JwkKeySource.load(rotation.resolve("active.jwks").toString(), null, true);
        var retired = JwkKeySource.load(rotation.resolve("retired.jwks").toString(), null, true);
        var config = new LxAuthorizationServerConfiguration();
        assertThat(sign(old).getHeaders().get("kid")).isEqualTo(sign(prepared).getHeaders().get("kid"));
        assertThat(sign(next).getHeaders().get("kid")).isNotEqualTo(sign(old).getHeaders().get("kid"));
        assertThat(sign(retired).getHeaders().get("kid")).isEqualTo(sign(next).getHeaders().get("kid"));
        assertThat(config.jwtDecoder(prepared).decode(sign(next).getTokenValue()).getSubject()).isEqualTo("123");
        assertThat(config.jwtDecoder(next).decode(sign(old).getTokenValue()).getSubject()).isEqualTo("123");
        assertThatThrownBy(() -> config.jwtDecoder(retired).decode(sign(old).getTokenValue()))
            .isInstanceOf(org.springframework.security.oauth2.jwt.JwtException.class);
        assertThatIllegalStateException().isThrownBy(() -> SigningKeyBundle.create(first, current));
        assertThat(Files.readString(current)).isEqualTo(saved);
    }

    @Test
    void singleJwkSharedAcrossInstancesAndRestartThenPublicOverlap() throws Exception {
        var old = key("old");
        Path path = Files.writeString(dir.resolve("key.json"), old.toJSONString());
        var first = JwkKeySource.load(path.toString(), null, true);
        var restarted = JwkKeySource.load(path.toString(), "old", true);
        var configuration = new LxAuthorizationServerConfiguration();
        var token = sign(first);
        assertThat(token.getHeaders()).containsEntry("kid", "old");
        assertThat(configuration.jwtDecoder(restarted).decode(token.getTokenValue()).getSubject()).isEqualTo("123");
        assertThat(configuration.jwtDecoder(first).decode(sign(restarted).getTokenValue()).getSubject()).isEqualTo("123");

        var next = key("next");
        Files.writeString(path, new JWKSet(List.of(old.toPublicJWK(), next)).toString(false));
        var rotated = JwkKeySource.load(path.toString(), "next", true);
        var published = rotated.get(new JWKSelector(new JWKMatcher.Builder().build()), null);
        assertThat(published).extracting(JWK::getKeyID).containsExactlyInAnyOrder("old", "next");
        assertThat(published).noneMatch(JWK::isPrivate);
        assertThat(sign(rotated).getHeaders()).containsEntry("kid", "next");
        assertThat(configuration.jwtDecoder(rotated).decode(token.getTokenValue()).getSubject()).isEqualTo("123");
        assertThat(configuration.jwtDecoder(rotated).decode(sign(rotated).getTokenValue()).getSubject()).isEqualTo("123");
    }

    @Test
    void rejectsAmbiguousUnavailableAndWrongPurposeKeysWithoutPrintingThem() throws Exception {
        var key = key("active");
        Path file = dir.resolve("keys");
        assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(null, null, true));
        assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(file.toString(), "active", false));
        for (String json : List.of("malformed-credential", "{}", "[]", key.toPublicJWK().toJSONString(),
            new RSAKey.Builder(key).keyID(null).build().toJSONString(),
            new RSAKey.Builder(key).keyUse(KeyUse.ENCRYPTION).build().toJSONString(),
            new RSAKey.Builder(key).algorithm(JWSAlgorithm.PS256).build().toJSONString(),
            new JWKSet(List.of(key, key.toPublicJWK())).toString(false),
            new JWKSet(List.of(key, key("other"))).toString(false))) {
            Files.writeString(file, json);
            assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(file.toString(), null, true))
                .withMessageNotContaining("malformed-credential").withMessageNotContaining(key.getModulus().toString());
        }
        Files.writeString(file, key.toJSONString());
        assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(file.toString(), "unknown", true));
        Files.writeString(file, " ".repeat(300_000));
        assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(file.toString(), "active", true));
    }

    @Test
    void localEphemeralInstancesDoNotShareKeys() {
        var first = JwkKeySource.load(null, null, false);
        var second = JwkKeySource.load("", null, false);
        assertThat(sign(first).getHeaders().get("kid")).isNotEqualTo(sign(second).getHeaders().get("kid"));
        assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(null, "requested", false));
    }

    @Test
    void authorizationCodeClientsRotateRefreshTokens() {
        var client = new LxAuthProperties.Client();
        client.setClientId("browser");
        client.setClientSecret(java.util.UUID.randomUUID().toString());
        client.setGrantTypes(List.of("authorization_code", "refresh_token"));
        client.setRedirectUris(List.of("https://app.example.org/bff/callback"));
        var properties = new LxAuthProperties();
        properties.getClients().put("browser", client);
        var config = new LxAuthorizationServerConfiguration();

        var repository = config.registeredClientRepository(properties, config.passwordEncoder());

        assertThat(repository.findByClientId("browser").getTokenSettings().isReuseRefreshTokens()).isFalse();
    }

    @Test
    void clientInternalIdsAreStableAcrossServerRestarts() {
        var client = new LxAuthProperties.Client();
        client.setClientId("service");
        client.setClientSecret(java.util.UUID.randomUUID().toString());
        client.setGrantTypes(List.of("client_credentials"));
        var properties = new LxAuthProperties();
        properties.getClients().put("service", client);
        var config = new LxAuthorizationServerConfiguration();
        var one = config.registeredClientRepository(properties, config.passwordEncoder());
        var two = config.registeredClientRepository(properties, config.passwordEncoder());
        String id = one.findByClientId("service").getId();
        assertThat(two.findById(id)).isNotNull();
    }
}
