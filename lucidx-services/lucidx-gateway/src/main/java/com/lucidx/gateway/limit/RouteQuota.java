package com.lucidx.gateway.limit;
import reactor.core.publisher.Mono;

@FunctionalInterface
interface RouteQuota {
    Mono<Boolean> acquire(String route, String identity, int rate, int burst);
}
