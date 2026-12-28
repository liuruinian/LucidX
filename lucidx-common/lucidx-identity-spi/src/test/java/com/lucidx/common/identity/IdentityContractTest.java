package com.lucidx.common.identity;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class IdentityContractTest {

	private static final Instant NOW = Instant.parse("2026-12-28T00:00:00Z");

	@Test
	void capabilityAndProtocolTaxonomyShouldBeExplicit() {
		assertThat(IdentityCapability.values()).containsExactly(IdentityCapability.TENANT_IDP,
			IdentityCapability.MFA, IdentityCapability.SCIM, IdentityCapability.LDAP, IdentityCapability.SAML);
		assertThat(IdentityProtocol.values()).containsExactly(IdentityProtocol.OIDC, IdentityProtocol.SAML,
			IdentityProtocol.LDAP);
	}

	@Test
	void providerAndSubjectReferencesShouldBeTenantScopedAndBounded() {
		IdentityProviderRef provider = new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC,
			"https://issuer.example.invalid/tenant");
		IdentitySubjectRef subject = new IdentitySubjectRef(7L, 8L, "entra-1", "external-user-1");

		assertThat(provider.tenantId()).isEqualTo(7L);
		assertThat(subject.userId()).isEqualTo(8L);
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(0L, "entra-1", IdentityProtocol.OIDC, "https://issuer.example.invalid"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "bad provider", IdentityProtocol.OIDC, "https://issuer.example.invalid"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", null, "https://issuer.example.invalid"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC, " "));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC, "not-a-uri"));
		String credentialIssuer = "https://" + "user" + ":" + "placeholder" + "@issuer.example.invalid";
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC, credentialIssuer));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC,
				"https://issuer.example.invalid?token=secret"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC,
				"https://issuer.example.invalid/#fragment"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentitySubjectRef(7L, 0L, "entra-1", "external-user-1"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentitySubjectRef(7L, 8L, "entra-1", "bad\nsubject"));
	}

	@Test
	void identityReferencesShouldRedactIssuerAndExternalSubject() {
		IdentityProviderRef provider = new IdentityProviderRef(7L, "entra-1", IdentityProtocol.OIDC,
			"https://issuer.example.invalid/tenant");
		IdentitySubjectRef subject = new IdentitySubjectRef(7L, 8L, "entra-1", "external-user-1");
		IdentityBindingChangedEvent binding = new IdentityBindingChangedEvent(UUID.randomUUID().toString(), 7L,
			8L, "entra-1", "external-user-1", NOW);

		assertThat(provider.toString()).contains("issuer=****").doesNotContain("issuer.example.invalid");
		assertThat(subject.toString()).contains("externalSubject=****").doesNotContain("external-user-1");
		assertThat(binding.toString()).contains("externalSubject=****").doesNotContain("external-user-1");
	}

	@Test
	void mfaChallengeShouldValidateIdentityAndProofShouldRedactSecret() {
		MfaChallenge challenge = new MfaChallenge(UUID.randomUUID().toString(), 7L, 8L, MfaMethod.WEBAUTHN,
			NOW.plusSeconds(300));
		MfaProof proof = new MfaProof(7L, 8L, challenge.challengeId(), "sensitive-proof");

		assertThat(challenge.method()).isEqualTo(MfaMethod.WEBAUTHN);
		assertThat(proof.toString()).contains(challenge.challengeId()).doesNotContain("sensitive-proof");
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaChallenge("not-a-uuid", 7L, 8L, MfaMethod.TOTP, NOW));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaChallenge(UUID.randomUUID().toString(), 7L, 8L, null, NOW));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaChallenge(UUID.randomUUID().toString(), 7L, 8L, MfaMethod.TOTP, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaProof(7L, 8L, "not-a-uuid", "proof"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaProof(7L, 8L, UUID.randomUUID().toString(), " "));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaProof(0L, 8L, UUID.randomUUID().toString(), "proof"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new MfaProof(7L, 0L, UUID.randomUUID().toString(), "proof"));
	}

	@Test
	void scimCreateMayOmitUserButUpdateAndDeactivateMustNot() {
		ScimCommand create = new ScimCommand(7L, "entra-1", "external-1", ScimOperation.CREATE, null);
		ScimCommand update = new ScimCommand(7L, "entra-1", "external-1", ScimOperation.UPDATE, 8L);
		ScimCommand deactivate = new ScimCommand(7L, "entra-1", "external-1", ScimOperation.DEACTIVATE, 8L);

		assertThat(create.userId()).isNull();
		assertThat(update.userId()).isEqualTo(8L);
		assertThat(deactivate.operation()).isEqualTo(ScimOperation.DEACTIVATE);
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimCommand(7L, "entra-1", "external-1", ScimOperation.UPDATE, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimCommand(7L, "bad provider", "external-1", ScimOperation.CREATE, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimCommand(7L, "entra-1", "external-1", ScimOperation.DEACTIVATE, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimCommand(7L, "entra-1", "external-1", null, 8L));
	}

	@Test
	void scimResultAndEventsShouldValidateStableMetadata() {
		ScimResult applied = new ScimResult(7L, "entra-1", "external-1", ScimOperation.CREATE, 8L, true, null);
		ScimResult rejected = new ScimResult(7L, "entra-1", "external-1", ScimOperation.UPDATE, 8L, false,
			"USER_NOT_FOUND");
		ScimResult failedCreate = new ScimResult(7L, "entra-1", "external-2", ScimOperation.CREATE, null, false,
			"VALIDATION_FAILED");
		IdentityBindingChangedEvent binding = new IdentityBindingChangedEvent(UUID.randomUUID().toString(), 7L,
			8L, "entra-1", "external-1", NOW);
		MfaStateChangedEvent mfa = new MfaStateChangedEvent(UUID.randomUUID().toString(), 7L, 8L,
			MfaMethod.TOTP, true, NOW);
		ScimSyncEvent sync = new ScimSyncEvent(UUID.randomUUID().toString(), 7L, "entra-1", "external-1",
			ScimOperation.UPDATE, false, "CONFLICT", NOW);

		assertThat(applied.applied()).isTrue();
		assertThat(rejected.reasonCode()).isEqualTo("USER_NOT_FOUND");
		assertThat(failedCreate.userId()).isNull();
		assertThat(failedCreate.tenantId()).isEqualTo(7L);
		assertThat(failedCreate.providerId()).isEqualTo("entra-1");
		assertThat(binding.externalSubject()).isEqualTo("external-1");
		assertThat(mfa.enrolled()).isTrue();
		assertThat(sync.succeeded()).isFalse();
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimResult(7L, "entra-1", "external-1", ScimOperation.CREATE, 8L, false, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimResult(7L, "entra-1", "external-1", ScimOperation.CREATE, null, true, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimResult(7L, "entra-1", "external-1", ScimOperation.UPDATE, null, false,
				"USER_NOT_FOUND"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimResult(0L, "entra-1", "external-1", ScimOperation.CREATE, 8L, true, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimResult(7L, "bad provider", "external-1", ScimOperation.CREATE, 8L, true, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IdentityBindingChangedEvent("bad", 7L, 8L, "entra-1", "external-1", NOW));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new ScimSyncEvent(UUID.randomUUID().toString(), 7L, "entra-1", "external-1",
				ScimOperation.UPDATE, false, "bad reason", NOW));
	}

	@Test
	void portsShouldExposeOnlyFrameworkFreeTypes() {
		for (Class<?> port : List.of(IdentityProviderDirectory.class, MfaService.class, ScimProvisioner.class)) {
			for (Method method : port.getDeclaredMethods()) {
				assertFrameworkFree(method.getReturnType());
				for (Class<?> parameter : method.getParameterTypes()) {
					assertFrameworkFree(parameter);
				}
			}
		}
	}

	private static void assertFrameworkFree(Class<?> type) {
		String packageName = type.getPackageName();
		assertThat(packageName.startsWith("java.") || packageName.startsWith("com.lucidx.common.identity"))
			.as("port type must be framework-free: %s", type.getName()).isTrue();
	}
}
