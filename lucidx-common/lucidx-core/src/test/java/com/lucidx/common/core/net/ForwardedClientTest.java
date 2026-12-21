package com.lucidx.common.core.net;
import java.net.InetSocketAddress;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ForwardedClientTest {
    @Test
    void malformedAmbiguousOrUntrustedChainsCannotChangeThePeer() {
        var remote = new InetSocketAddress("192.0.2.2", 80);
        var proxy = List.of("192.0.2.2");
        assertThat(ForwardedClient.address(null, null, null, null, "anon")).isEqualTo("anon");
        for (List<String> input : List.of(List.of("a", "b"), List.of("x".repeat(1025)),
                List.of("a,".repeat(16)), List.of("invalid"), proxy)) {
            assertThat(ForwardedClient.address(remote, input, proxy,
                ip -> ip.equals("192.0.2.2") ? remote.getAddress() : null, "anon")).isEqualTo("192.0.2.2");
        }
        var direct = new InetSocketAddress("198.51.100.9", 443);
        assertThat(ForwardedClient.address(remote, List.of("forged, 198.51.100.9, 192.0.2.2"),
            proxy, ip -> ip.equals("192.0.2.2") ? remote.getAddress() : direct.getAddress(), "anon"))
            .isEqualTo("198.51.100.9");
    }
}
