package com.lucidx.bff.auth;

import java.util.ArrayList;
import java.util.List;

import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BffConfidentialityTest {

	@Test
	void diagnosticsNeverIncludeLoginValuesOrSecrets() {
		String marker = "private-detail";
		BffDtos.SasAuthorizationCodeRequest request = new BffDtos.SasAuthorizationCodeRequest("acme",
				marker, marker, "client",
			marker, "http://localhost", "openid", marker, marker, marker, "S256");
		BffDtos.Profile profile = new BffDtos.Profile("1", marker, "2", "acme", "ROW",
			List.of(marker), List.of(marker), 1);
		List<Object> values = List.of(
			new BffDtos.LoginRequest("acme", marker, marker, false),
			new BffDtos.CsrfResponse(marker),
			profile,
			new BffDtos.LoginResponse(profile, marker, 30),
			new BffDtos.SessionResponse(profile, marker, 30),
			new BffDtos.TokenResponse(marker, marker, 30, "openid", marker),
			new BffAuthService.LoginResult(marker, new BffSession()),
			new BffAuthService.SessionHandle(marker, new BffSession()),
			request,
			new BffDtos.OidcStart("acme", marker, marker, marker),
			new BffDtos.OidcCallback(request, marker, marker, marker),
			new BffDtos.SasAuthorizationCodeResponse(marker, "http://localhost", marker),
			new BffDtos.OAuth2ErrorResponse("error", marker));
		assertThat(values).allSatisfy(value -> assertThat(value.toString()).doesNotContain(marker));
	}

	@Test
	void originConfigurationCannotBeRelaxedThroughAnAliasedList() {
		LxBffProperties config = new LxBffProperties();
		List<String> accepted = new ArrayList<>(List.of("https://frontend.invalid"));
		config.setAllowedOrigins(accepted);
		accepted.clear();

		assertThat(config.getAllowedOrigins()).containsExactly("https://frontend.invalid");
	}

	@Test
	void sessionRetainsAnImmutableSnapshotOfGrants() {
		BffSession session = new BffSession();
		List<String> grants = new ArrayList<>(List.of("view"));
		session.setPermissions(grants);
		session.setRoles(grants);
		grants.clear();

		assertThat(session.getPermissions()).containsExactly("view");
		assertThat(session.getRoles()).containsExactly("view");
	}

	@Test
	void profileCollectsADefensiveCopyOfPermissionsAndRoles() {
		List<String> grants = new ArrayList<>(List.of("view"));
		BffDtos.Profile profile = new BffDtos.Profile("1", "alice", "2", "acme", "ROW", grants, grants, 1);
		grants.clear();

		assertThat(profile.permissions()).containsExactly("view");
		assertThat(profile.roles()).containsExactly("view");
	}
}
