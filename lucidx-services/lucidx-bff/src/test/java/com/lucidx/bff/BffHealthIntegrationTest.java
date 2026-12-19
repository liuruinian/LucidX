package com.lucidx.bff;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Live integration contract for a deployed BFF service. */
class BffHealthIntegrationTest {

    @Test
    void actuatorHealthShouldBeUp() throws Exception {
        assumeTrue(Boolean.getBoolean("lucidx.integration.enabled"));
        String baseUrl = System.getProperty("lucidx.integration.bff-url", "http://127.0.0.1:8083");
        HttpResponse<String> response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create(baseUrl + "/actuator/health"))
                .header("Accept", "application/json")
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"UP\""), response.body());
    }
}
