package com.lucidx.bff.web;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSession;
import com.lucidx.bff.auth.BffSessionService;
import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BffStreamingTest {
	private static final Duration TIMEOUT = Duration.ofSeconds(3);

	private final BffAuthService auth = mock(BffAuthService.class);

	private final BffSessionService sessions = mock(BffSessionService.class);

	private final LxBffProperties properties = new LxBffProperties();

	private HttpHeaders sent;

	private final MockServerWebExchange exchange = MockServerWebExchange.from(
		MockServerHttpRequest.get("/bff/api/system/file/1/download")
			.cookie(new HttpCookie("lx_session", "session"))
			.header("Connection", "X-Hop")
			.header("X-Hop", "private")
			.header("X-CSRF-Token", "browser-only")
	);

	@BeforeEach
	void setUp() {
		BffSession session = new BffSession();
		session.setAccessToken("bearer");
		BffAuthService.SessionHandle active = new BffAuthService.SessionHandle("session", session);
		when(this.auth.requireProxySession("session")).thenReturn(Mono.just(active));
		when(this.auth.refreshIfNeeded(active)).thenReturn(Mono.just(active));
	}

	@Test
	void stripsBrowserCredentialsAndConnectionSpecificHeadersBeforeCallingTheGateway() {
		ClientResponse upstream = ClientResponse.create(HttpStatus.NO_CONTENT).build();

		controller(upstream).proxy(this.exchange).block(TIMEOUT);

		assertThat(this.sent.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer bearer");
		assertThat(this.sent.getFirst(HttpHeaders.COOKIE)).isNull();
		assertThat(this.sent.getFirst("X-Hop")).isNull();
		assertThat(this.sent.getFirst("X-CSRF-Token")).isNull();
	}

	@Test
	void signalsOnlyBffRotationAndForwardsNoBrowserSecret() {
		ClientResponse upstream = ClientResponse.create(HttpStatus.NO_CONTENT)
			.header("X-Lx-Session-Rotated", "forged")
			.build();
		BffSession session = new BffSession();
		session.setAccessToken("access");
		session.setCsrfToken("csrf-private");
		session.setLastSeenAt(java.time.Instant.parse("2099-01-01T00:00:00Z"));
		session.setAbsoluteExpiresAt(java.time.Instant.parse("2099-01-01T00:00:00Z").plusSeconds(5000));
		BffAuthService.SessionHandle active = new BffAuthService.SessionHandle("rotated", session);
		when(this.auth.requireProxySession("session")).thenReturn(Mono.just(active));
		when(this.auth.refreshIfNeeded(active)).thenReturn(Mono.just(active));

		controller(upstream).proxy(this.exchange).block(TIMEOUT);

		HttpHeaders headers = this.exchange.getResponse().getHeaders();
		assertThat(headers.get("X-Lx-Session-Rotated")).containsExactly("true");
		assertThat(headers.getFirst(HttpHeaders.SET_COOKIE)).contains("lx_session=rotated", "HttpOnly");
		assertThat(headers.getCacheControl()).isEqualTo("no-store");
		assertThat(headers.toString()).doesNotContain("csrf-private");
	}

	@Test
	void streamsFourMiBWithoutForwardingBrowserOrUpstreamSecrets() {
		int size = 4 * 1024 * 1024;
		ClientResponse upstream = ClientResponse.create(HttpStatus.OK)
			.header(HttpHeaders.CONTENT_LENGTH, Integer.toString(size))
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=file.txt")
			.header(HttpHeaders.CONTENT_TYPE, "application/octet-stream")
			.header(HttpHeaders.SET_COOKIE, "upstream-only=forbidden")
			.header(HttpHeaders.CONNECTION, "X-Private")
			.header("X-Private", "hidden")
			.body(chunks(512))
			.build();
		AtomicLong written = new AtomicLong();
		this.exchange.getResponse().setWriteHandler(buffers -> buffers
			.doOnNext(buffer -> {
				written.addAndGet(buffer.readableByteCount());
				DataBufferUtils.release(buffer);
			})
			.then());

		controller(upstream).proxy(this.exchange).block(TIMEOUT);

		assertThat(written.get()).isEqualTo(size);
		HttpHeaders headers = this.exchange.getResponse().getHeaders();
		assertThat(headers.getContentLength()).isEqualTo(size);
		assertThat(headers.getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("file.txt");
		assertThat(headers.getFirst(HttpHeaders.SET_COOKIE)).isNull();
		assertThat(headers.getFirst("X-Private")).isNull();
	}

	@Test
	void cancelledDownloadStopsTheUpstreamPublisherAfterTheFirstChunk() {
		AtomicBoolean cancelled = new AtomicBoolean();
		AtomicLong received = new AtomicLong();
		ClientResponse upstream = ClientResponse.create(HttpStatus.OK)
			.body(chunks(512)
				.doOnNext(buffer -> received.incrementAndGet())
				.doOnCancel(() -> cancelled.set(true)))
			.build();
		this.exchange.getResponse().setWriteHandler(buffers -> buffers
			.take(1)
			.doOnNext(DataBufferUtils::release)
			.then());

		controller(upstream).proxy(this.exchange).block(TIMEOUT);

		assertThat(cancelled).isTrue();
		assertThat(received.get()).isOne();
	}

	@Test
	void rejectsOversizedContentLengthBeforeCommittingHeaders() {
		ClientResponse upstream = ClientResponse.create(HttpStatus.OK)
			.header(HttpHeaders.CONTENT_LENGTH, "2147483647")
			.body(chunks(1))
			.build();

		assertThatThrownBy(() -> controller(upstream).proxy(this.exchange).block(TIMEOUT))
			.isInstanceOfSatisfying(BffException.class,
				error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
		assertThat(this.exchange.getResponse().isCommitted()).isFalse();
	}

	@Test
	void oversizedAndUnauthorizedUpstreamsAreCancelledInsteadOfDrained() {
		when(this.sessions.delete("session")).thenReturn(Mono.empty());

		for (HttpStatus status : new HttpStatus[]{HttpStatus.OK, HttpStatus.UNAUTHORIZED}) {
			AtomicLong received = new AtomicLong();
			AtomicBoolean cancelled = new AtomicBoolean();
			ClientResponse upstream = ClientResponse.create(status)
				.header(HttpHeaders.CONTENT_LENGTH, "2147483647")
				.body(chunks(20)
					.doOnNext(buffer -> received.incrementAndGet())
					.doOnCancel(() -> cancelled.set(true)))
				.build();

			Mono<Void> result = controller(upstream).proxy(this.exchange);
			if (status == HttpStatus.OK) {
				assertThatThrownBy(() -> result.block(TIMEOUT)).isInstanceOf(BffException.class);
			}
			else {
				result.block(TIMEOUT);
				assertThat(this.exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
			}

			assertThat(cancelled).isTrue();
			assertThat(received.get()).isLessThanOrEqualTo(1);
		}
	}

	@Test
	void rejectsOversizedHeadersWithoutWaitingForAnUpstreamByte() {
		AtomicBoolean subscribed = new AtomicBoolean();
		AtomicBoolean cancelled = new AtomicBoolean();
		Flux<DataBuffer> stalled = Flux.defer(() -> {
			if (!subscribed.compareAndSet(false, true)) {
				return Flux.empty();
			}
			return Flux.<DataBuffer>never().doOnCancel(() -> cancelled.set(true));
		});
		ClientResponse upstream = ClientResponse.create(HttpStatus.OK)
			.header(HttpHeaders.CONTENT_LENGTH, "2147483647")
			.body(stalled)
			.build();

		assertThatThrownBy(() -> controller(upstream).proxy(this.exchange).block(TIMEOUT))
			.isInstanceOf(BffException.class);
		assertThat(cancelled).isTrue();
	}

	@Test
	void stopsUnknownLengthResponsesAtTheConfiguredLimit() {
		this.properties.getGateway().setMaxResponseBytes(262_144);
		ClientResponse upstream = ClientResponse.create(HttpStatus.OK)
			.body(chunks(33))
			.build();
		AtomicLong written = new AtomicLong();
		this.exchange.getResponse().setWriteHandler(buffers -> buffers
			.doOnNext(buffer -> {
				written.addAndGet(buffer.readableByteCount());
				DataBufferUtils.release(buffer);
			})
			.then());

		assertThatThrownBy(() -> controller(upstream).proxy(this.exchange).block(TIMEOUT))
			.isInstanceOf(BffException.class);
		assertThat(written.get()).isEqualTo(262_144);
	}

	@Test
	void errorResponseIsSizeBoundedAndNeverForwardedAfterOverflow() {
		ClientResponse upstream = ClientResponse.create(HttpStatus.FORBIDDEN)
			.body(chunks(33))
			.build();

		assertThatThrownBy(() -> controller(upstream).proxy(this.exchange).block(TIMEOUT))
			.isInstanceOfSatisfying(BffException.class,
				error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
		assertThat(this.exchange.getResponse().isCommitted()).isFalse();
	}

	@Test
	void replacesUnauthorizedResponseWithSessionExpiryWithoutForwardingItsBody() {
		ClientResponse upstream = ClientResponse.create(HttpStatus.UNAUTHORIZED)
			.header(HttpHeaders.SET_COOKIE, "private=upstream")
			.body("sensitive reason")
			.build();
		when(this.sessions.delete("session")).thenReturn(Mono.empty());

		controller(upstream).proxy(this.exchange).block(TIMEOUT);

		verify(this.sessions).delete("session");
		assertThat(this.exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
		HttpHeaders headers = this.exchange.getResponse().getHeaders();
		assertThat(headers.getFirst("X-Lx-Session-Expired")).isEqualTo("true");
		assertThat(headers.getFirst(HttpHeaders.SET_COOKIE)).contains("lx_session=").doesNotContain("private");
		assertThat(this.exchange.getResponse().getBodyAsString().block(TIMEOUT))
			.contains("401").doesNotContain("sensitive reason");
	}

	private Flux<DataBuffer> chunks(int count) {
		// 仿真网络响应只能消费一次。WebClient 在结束后会主动释放未消费的响应。
		AtomicBoolean subscribed = new AtomicBoolean();
		return Flux.defer(() -> {
			if (!subscribed.compareAndSet(false, true)) {
				return Flux.empty();
			}
			return Flux.range(0, count)
				.map(index -> DefaultDataBufferFactory.sharedInstance.wrap(new byte[8192]));
		});
	}

	private BffProxyController controller(ClientResponse response) {
		WebClient gateway = WebClient.builder()
			.exchangeFunction(request -> {
				this.sent = request.headers();
				return Mono.just(response);
			})
			.build();
		return new BffProxyController(this.auth, this.sessions, new BffRequestService(this.properties),
			gateway, this.properties, JsonMapper.builder().build());
	}
}
