package com.lucidx.bff.web;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpHeaders;

final class ProxyHeaders {
    private static final Set<String> EXCLUDED = Set.of(
        "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
        "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length",
        "authorization", "cookie", "set-cookie", "x-csrf-token", "x-lx-internal-token",
        "x-lx-session-expired", "proxy-connection"
    );

    private ProxyHeaders() {
    }

    /** RFC 9110 第 7.6.1 节 要求同时移除 Connection 中动态声明的逐跳头。 */
    static HttpHeaders copy(HttpHeaders source) {
        var excluded = new HashSet<>(EXCLUDED);
        for (String name : source.getConnection()) {
            excluded.add(name.toLowerCase(Locale.ROOT));
        }

        var headers = new HttpHeaders();
        source.forEach((name, values) -> {
            if (!excluded.contains(name.toLowerCase(Locale.ROOT))) {
                headers.addAll(name, values);
            }
        });
        return headers;
    }
}
