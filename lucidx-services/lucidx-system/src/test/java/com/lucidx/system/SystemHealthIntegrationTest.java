package com.lucidx.system;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Live integration contract for a deployed System service.
 * Enable with {@code -Dlucidx.integration.enabled=true}.
 */
class SystemHealthIntegrationTest {

    @Test
    void actuatorHealthShouldBeUp() throws Exception {
        assumeTrue(Boolean.getBoolean("lucidx.integration.enabled"));
        assertHealth(System.getProperty("lucidx.integration.system-url", "http://127.0.0.1:8082"));
    }

    private void assertHealth(String baseUrl) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/actuator/health"))
            .header("Accept", "application/json")
            .GET()
            .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"UP\""), response.body());
    }
}
