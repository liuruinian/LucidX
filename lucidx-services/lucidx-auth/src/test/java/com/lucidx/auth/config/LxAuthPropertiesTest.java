package com.lucidx.auth.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LxAuthPropertiesTest {

	@Test
	void setClientsProtectsTheClientMapAndGrantLists() {
		LxAuthProperties settings = new LxAuthProperties();
		LxAuthProperties.Client client = new LxAuthProperties.Client();
		List<String> grants = new ArrayList<>(List.of("authorization_code"));
		client.setGrantTypes(grants);
		Map<String, LxAuthProperties.Client> clients = new HashMap<>();
		clients.put("browser", client);
		settings.setClients(clients);

		grants.clear();
		clients.clear();

		assertThat(settings.getClients()).containsOnlyKeys("browser");
		assertThat(settings.getClients().get("browser").getGrantTypes()).containsExactly("authorization_code");
		assertThatThrownBy(settings.getClients()::clear).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(client.getGrantTypes()::clear).isInstanceOf(UnsupportedOperationException.class);
	}
}
