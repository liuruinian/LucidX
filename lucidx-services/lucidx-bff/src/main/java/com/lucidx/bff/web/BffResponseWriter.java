package com.lucidx.bff.web;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.reactive.function.client.ClientResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import com.lucidx.bff.auth.BffException;
import com.lucidx.common.core.ErrorCode;

/**
 * 在 WebClient 的 exchangeToMono 回调中完成消费，让浏览器写入速度决定上游请求量。
 * 下游已提交后再超限必须中止连接，不能将错误 JSON 拼入二进制文件。
 */
final class BffResponseWriter {
    private static final int BUFFER_LIMIT = 256 * 1024;

    private final int maxBytes;

    BffResponseWriter(int maxBytes) {
        this.maxBytes = maxBytes;
    }

    Mono<Void> write(ClientResponse source, ServerHttpResponse target, HttpHeaders headers, boolean head) {
        long declared = source.headers().contentLength().orElse(-1);
        if (head || source.statusCode().value() == 304 || source.statusCode().value() == 204) {
            prepare(target, source, headers, declared);
            return target.setComplete();
        }

        boolean error = !source.statusCode().is2xxSuccessful();
        int limit = error ? BUFFER_LIMIT : maxBytes;
        if (declared > limit) {
            return Mono.error(tooLarge());
        }

        Flux<DataBuffer> body = source.bodyToFlux(DataBuffer.class);
        if (error || (declared >= 0 && declared <= BUFFER_LIMIT)) {
            return DataBufferUtils.join(body, BUFFER_LIMIT)
                .map(this::readAndRelease)
                .defaultIfEmpty(new byte[0])
                .onErrorMap(DataBufferLimitException.class, failure -> tooLarge())
                .flatMap(bytes -> {
                    prepare(target, source, headers, bytes.length);
                    return target.writeWith(Mono.just(target.bufferFactory().wrap(bytes)));
                });
        }

        prepare(target, source, headers, declared);
        return target.writeWith(bounded(body));
    }

    private void prepare(ServerHttpResponse target, ClientResponse source, HttpHeaders headers, long size) {
        target.setStatusCode(source.statusCode());
        var outgoing = target.getHeaders();
        headers.forEach((name, values) -> {
            if (!outgoing.containsHeader(name)) {
                outgoing.addAll(name, values);
            }
        });
        if (size >= 0 && source.statusCode().value() != 204) {
            outgoing.setContentLength(size);
        }
    }

    private byte[] readAndRelease(DataBuffer buffer) {
        try {
            byte[] content = new byte[buffer.readableByteCount()];
            buffer.read(content);
            return content;
        } finally {
            DataBufferUtils.release(buffer);
        }
    }

    private Flux<DataBuffer> bounded(Flux<DataBuffer> source) {
        return Flux.defer(() -> {
            var budget = new ByteBudget(maxBytes);
            return source.map(budget::check)
                .doOnDiscard(DataBuffer.class, DataBufferUtils::release);
        });
    }

    private static BffException tooLarge() {
        return new BffException(HttpStatus.BAD_GATEWAY, ErrorCode.REMOTE_CALL_FAILED.getCode(), "上游响应超过代理大小限制");
    }

    private static final class ByteBudget {
        private int remaining;

        private ByteBudget(int maxBytes) {
            remaining = maxBytes;
        }

        private DataBuffer check(DataBuffer buffer) {
            if (buffer.readableByteCount() > remaining) {
                DataBufferUtils.release(buffer);
                throw tooLarge();
            }
            remaining -= buffer.readableByteCount();
            return buffer;
        }
    }
}
