package com.lucidx.bff.web;

import com.lucidx.bff.auth.BffException;
import com.lucidx.common.core.ErrorCode;
import org.jspecify.annotations.Nullable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.reactive.function.client.ClientResponse;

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

	Mono<Void> write(ClientResponse source, ServerHttpResponse target,
			HttpHeaders headers, boolean head) {
		long declared = source.headers().contentLength().orElse(-1);
		if (head || source.statusCode().value() == 304 || source.statusCode().value() == 204) {
			prepare(target, source, headers, declared);
			return target.setComplete();
		}

		boolean error = !source.statusCode().is2xxSuccessful();
		int limit = error ? BUFFER_LIMIT : this.maxBytes;
		if (declared > limit) {
			return cancelBody(source).then(Mono.error(tooLarge()));
		}

		Flux<DataBuffer> body = source.bodyToFlux(DataBuffer.class);
		if (MediaType.TEXT_EVENT_STREAM.isCompatibleWith(source.headers().contentType().orElse(null))) {
			headers.remove(HttpHeaders.CONTENT_LENGTH);
			prepare(target, source, headers, -1);
			return target.writeWith(body.doOnDiscard(DataBuffer.class, DataBufferUtils::release));
		}
		if (error || (declared >= 0 && declared <= BUFFER_LIMIT)) {
			return DataBufferUtils.join(body, BUFFER_LIMIT)
				.map(this::readAndRelease)
				.defaultIfEmpty(new byte[0])
				.onErrorMap(DataBufferLimitException.class, BffResponseWriter::tooLarge)
				.flatMap(bytes -> {
					prepare(target, source, headers, bytes.length);
					return target.writeWith(Mono.just(target.bufferFactory().wrap(bytes)));
				});
		}

		prepare(target, source, headers, declared);
		return target.writeWith(bounded(body));
	}

	// WebClient 会在回调退出后读取未消费的正文。立即取消订阅，即使上游只发送了响应头。
	Mono<Void> cancelBody(ClientResponse source) {
		// 先建立正文订阅再触发空结果。若已有同步数据，最多取出并释放一块。
		Mono<Void> first = source.bodyToFlux(DataBuffer.class)
			.take(1)
			.doOnNext(DataBufferUtils::release)
			.doOnDiscard(DataBuffer.class, DataBufferUtils::release)
			.then();
		return Mono.firstWithSignal(first, Mono.empty());
	}

	private void prepare(ServerHttpResponse target, ClientResponse source,
			HttpHeaders headers, long size) {
		target.setStatusCode(source.statusCode());
		HttpHeaders outgoing = target.getHeaders();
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
		}
		finally {
			DataBufferUtils.release(buffer);
		}
	}

	private Flux<DataBuffer> bounded(Flux<DataBuffer> source) {
		return Flux.defer(() -> {
			ByteBudget budget = new ByteBudget(this.maxBytes);
			return source.map(budget::check)
				.doOnDiscard(DataBuffer.class, DataBufferUtils::release);
		});
	}

	private static BffException tooLarge() {
		return tooLarge(null);
	}

	private static BffException tooLarge(@Nullable DataBufferLimitException cause) {
		return new BffException(HttpStatus.BAD_GATEWAY,
			ErrorCode.REMOTE_CALL_FAILED.getCode(), "上游响应超过代理大小限制", cause);
	}

	private static final class ByteBudget {
		private int remaining;

		private ByteBudget(int maxBytes) {
			this.remaining = maxBytes;
		}

		private DataBuffer check(DataBuffer buffer) {
			if (buffer.readableByteCount() > this.remaining) {
				DataBufferUtils.release(buffer);
				throw tooLarge();
			}
			this.remaining -= buffer.readableByteCount();
			return buffer;
		}
	}
}
