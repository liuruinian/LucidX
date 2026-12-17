package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;

class BffAuthClientTest {

    @Test
    void internalTokenRejectionShouldBeReportedAsServiceUnavailable() {
        WebClient webClient = WebClient.builder()
                .exchangeFunction(request -> Mono.just(ClientResponse.create(HttpStatus.UNAUTHORIZED)
                        .header("Content-Type", "application/json")
                        .body("{\"code\":401,\"msg\":\"内部认证失败\",\"success\":false}")
                        .build()))
                .build();
        BffAuthClient client = new BffAuthClient(webClient, new LxBffProperties(), new ObjectMapper());

        StepVerifier.create(client.issueCode(new BffDtos.SasAuthorizationCodeRequest(
                        "platform", "admin", "secret", "lucidx-bff", "client-secret",
                        "http://localhost:3001/bff/callback", "openid profile api",
                        "state", "nonce", "challenge", "S256")))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(BffException.class);
                    BffException bffError = (BffException) error;
                    assertThat(bffError.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(bffError.getCode()).isEqualTo(1005);
                })
                .verify();
    }
}
