package com.lucidx.auth.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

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
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwkKeySourceTest {
	@TempDir
	Path dir;

	static RSAKey key(String id) throws Exception {
		return new RSAKeyGenerator(2048).keyID(id).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).generate();
	}

	static Jwt sign(JwkKeySource source) {
		Instant now = Instant.now();
		return source.encoder().encode(JwtEncoderParameters.from(JwtClaimsSet.builder()
			.issuer("https://auth.example.org").subject("123").issuedAt(now).expiresAt(now.plusSeconds(120)).build()));
	}

	@Test
	void operatorToolPreparesRotationWithoutOverwritingAnyActiveFile() throws Exception {
		Path first = this.dir.resolve("first");
		SigningKeyBundle.create(first, null);
		Path current = first.resolve("active.jwks");
		String saved = Files.readString(current);
		JwkKeySource old = JwkKeySource.load(current.toString(), null, true);
		Path rotation = this.dir.resolve("second");
		SigningKeyBundle.create(rotation, current);
		JwkKeySource prepared = JwkKeySource.load(rotation.resolve("prepare.jwks").toString(), null, true);
		JwkKeySource next = JwkKeySource.load(rotation.resolve("active.jwks").toString(), null, true);
		JwkKeySource retired = JwkKeySource.load(rotation.resolve("retired.jwks").toString(), null, true);
		LxAuthorizationServerConfiguration config = new LxAuthorizationServerConfiguration();
		assertThat(sign(old).getHeaders().get("kid")).isEqualTo(sign(prepared).getHeaders().get("kid"));
		assertThat(sign(next).getHeaders().get("kid")).isNotEqualTo(sign(old).getHeaders().get("kid"));
		assertThat(sign(retired).getHeaders().get("kid")).isEqualTo(sign(next).getHeaders().get("kid"));
		assertThat(config.jwtDecoder(prepared).decode(sign(next).getTokenValue()).getSubject()).isEqualTo("123");
		assertThat(config.jwtDecoder(next).decode(sign(old).getTokenValue()).getSubject()).isEqualTo("123");
		assertThatThrownBy(() -> config.jwtDecoder(retired).decode(sign(old).getTokenValue()))
			.isInstanceOf(org.springframework.security.oauth2.jwt.JwtException.class);
		assertThatThrownBy(() -> SigningKeyBundle.create(first, current))
			.isInstanceOf(IllegalStateException.class)
			.hasCauseInstanceOf(IllegalStateException.class)
			.hasStackTraceContaining("IllegalArgumentException")
			.hasStackTraceContaining("SigningKeyBundle.create")
			.hasMessageNotContaining(first.toString());
		assertThat(Files.readString(current)).isEqualTo(saved);
	}

	@Test
	void singleJwkSharedAcrossInstancesAndRestartThenPublicOverlap() throws Exception {
		RSAKey old = key("old");
		Path path = Files.writeString(this.dir.resolve("key.json"), old.toJSONString());
		JwkKeySource first = JwkKeySource.load(path.toString(), null, true);
		JwkKeySource restarted = JwkKeySource.load(path.toString(), "old", true);
		LxAuthorizationServerConfiguration configuration = new LxAuthorizationServerConfiguration();
		Jwt token = sign(first);
		assertThat(token.getHeaders()).containsEntry("kid", "old");
		assertThat(configuration.jwtDecoder(restarted).decode(token.getTokenValue()).getSubject()).isEqualTo("123");
		assertThat(configuration.jwtDecoder(first).decode(sign(restarted).getTokenValue()).getSubject())
				.isEqualTo("123");

		RSAKey next = key("next");
		Files.writeString(path, new JWKSet(List.of(old.toPublicJWK(), next)).toString(false));
		JwkKeySource rotated = JwkKeySource.load(path.toString(), "next", true);
		List<JWK> published = rotated.get(new JWKSelector(new JWKMatcher.Builder().build()), null);
		assertThat(published).extracting(JWK::getKeyID).containsExactlyInAnyOrder("old", "next");
		assertThat(published).noneMatch(JWK::isPrivate);
		assertThat(sign(rotated).getHeaders()).containsEntry("kid", "next");
		assertThat(configuration.jwtDecoder(rotated).decode(token.getTokenValue()).getSubject()).isEqualTo("123");
		assertThat(configuration.jwtDecoder(rotated).decode(sign(rotated).getTokenValue()).getSubject())
				.isEqualTo("123");
	}

	@Test
	void rejectsAmbiguousUnavailableAndWrongPurposeKeysWithoutPrintingThem() throws Exception {
		RSAKey key = key("active");
		Path file = this.dir.resolve("keys");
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
		JwkKeySource first = JwkKeySource.load(null, null, false);
		JwkKeySource second = JwkKeySource.load("", null, false);
		assertThat(sign(first).getHeaders().get("kid")).isNotEqualTo(sign(second).getHeaders().get("kid"));
		assertThatIllegalStateException().isThrownBy(() -> JwkKeySource.load(null, "requested", false));
	}

	@Test
	void authorizationCodeClientsRotateRefreshTokens() {
		LxAuthProperties.Client client = new LxAuthProperties.Client();
		client.setClientId("browser");
		client.setClientSecret(java.util.UUID.randomUUID().toString());
		client.setGrantTypes(List.of("authorization_code", "refresh_token"));
		client.setRedirectUris(List.of("https://app.example.org/bff/callback"));
		LxAuthProperties properties = new LxAuthProperties();
		properties.setClients(Map.of("browser", client));
		LxAuthorizationServerConfiguration config = new LxAuthorizationServerConfiguration();

		RegisteredClientRepository repository = config.registeredClientRepository(properties, config.passwordEncoder());

		assertThat(repository.findByClientId("browser").getTokenSettings().isReuseRefreshTokens()).isFalse();
	}

	@Test
	void clientInternalIdsAreStableAcrossServerRestarts() {
		LxAuthProperties.Client client = new LxAuthProperties.Client();
		client.setClientId("service");
		client.setClientSecret(java.util.UUID.randomUUID().toString());
		client.setGrantTypes(List.of("client_credentials"));
		LxAuthProperties properties = new LxAuthProperties();
		properties.setClients(Map.of("service", client));
		LxAuthorizationServerConfiguration config = new LxAuthorizationServerConfiguration();
		RegisteredClientRepository one = config.registeredClientRepository(properties, config.passwordEncoder());
		RegisteredClientRepository two = config.registeredClientRepository(properties, config.passwordEncoder());
		String id = one.findByClientId("service").getId();
		assertThat(two.findById(id)).isNotNull();
	}

	@Test
	void keyFailuresKeepDiagnosticLocationWithoutRawInput() {
		IllegalArgumentException original = new IllegalArgumentException("private-marker");
		Throwable safe = JwkKeySource.diagnosticCause(original);

		assertThat(safe).hasMessage("IllegalArgumentException").hasNoCause();
		assertThat(safe.getStackTrace()).containsExactly(original.getStackTrace());
	}
}
