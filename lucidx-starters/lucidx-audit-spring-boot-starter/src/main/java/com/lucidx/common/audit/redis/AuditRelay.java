package com.lucidx.common.audit.redis;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.redis.ReactiveAuditQueue.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/** Redis 结算受租约保护。中心以 eventId 去重，网络中断时允许重复投递。 */
public class AuditRelay {
	private static final Logger log = LoggerFactory.getLogger(AuditRelay.class);

	private final ReactiveAuditQueue queue;

	private final AuditDelivery delivery;

	private final AtomicBoolean running = new AtomicBoolean();

	private volatile ReactiveAuditQueue.Depth depth;

	private final LongAdder confirmed = new LongAdder();

	private final LongAdder errors = new LongAdder();

	public AuditRelay(ReactiveAuditQueue queue, AuditDelivery delivery) {
		this.queue = queue;
		this.delivery = delivery;
	}

	public Mono<Integer> drain() {
		return Mono.defer(() -> {
			if (!this.running.compareAndSet(false, true)) {
				return Mono.just(0);
			}
			return this.queue.depth()
				.doOnNext(current -> this.depth = current)
				.filter(current -> current.pending() > 0)
				.flatMap(current -> Mono.usingWhen(this.queue.acquire(), this::deliver, this.queue::release))
				.defaultIfEmpty(0)
				.doOnNext(this.confirmed::add)
				.doOnError(failure -> {
					this.depth = null;
					this.errors.increment();
					log.error("AUDIT_RELAY_FAILED source={} errorType={}", this.queue.source(),
							failure.getClass().getSimpleName());
				})
				.doFinally(signal -> this.running.set(false));
		});
	}

	public double pending() {
		ReactiveAuditQueue.Depth current = this.depth;
		return current == null ? Double.NaN : current.pending();
	}

	public double dead() {
		ReactiveAuditQueue.Depth current = this.depth;
		return current == null ? Double.NaN : current.dead();
	}

	public long confirmedCount() {
		return this.confirmed.sum();
	}

	public long errorCount() {
		return this.errors.sum();
	}

	private Mono<Integer> deliver(String lease) {
		return this.queue.read(lease)
			.collectList()
			.flatMap(rows -> {
				if (rows.isEmpty()) {
					return Mono.just(0);
				}

				Batch batch = prepare(rows);
				return confirmations(batch.events())
					.flatMap(confirmed -> settle(lease, batch, confirmed));
			});
	}

	private Batch prepare(List<ReactiveAuditQueue.Entry> rows) {
		Map<String, String> streamIds = new HashMap<>();
		Map<String, Result> decisions = new HashMap<>();
		List<AuditEvent> events = new ArrayList<>();
		for (ReactiveAuditQueue.Entry row : rows) {
			AuditEvent event;
			try {
				event = AuditJson.decode(row.payload());
			}
			catch (IllegalArgumentException invalid) {
				decisions.put(row.id(), Result.INVALID);
				continue;
			}
			if (event == null || event.source() != this.queue.source()) {
				decisions.put(row.id(), Result.INVALID);
				continue;
			}
			// 同一 eventId 只发送一条，下一轮由中心比较重复事件的摘要，避免共用一次 ACK。
			if (streamIds.putIfAbsent(event.eventId(), row.id()) == null) {
				events.add(event);
				decisions.put(row.id(), Result.RETRY);
			}
		}
		return new Batch(List.copyOf(events), streamIds, decisions);
	}

	private Mono<List<String>> confirmations(List<AuditEvent> events) {
		if (events.isEmpty()) {
			return Mono.just(List.of());
		}

		return Mono.defer(() -> this.delivery.confirmBatch(events))
			.timeout(Duration.ofSeconds(10))
			.switchIfEmpty(Mono.error(new IllegalStateException("审计中心未返回确认")))
			.onErrorResume(error -> {
				log.error("AUDIT_DELIVERY_FAILED source={} count={} errorType={}",
					this.queue.source(), events.size(), error.getClass().getSimpleName());
				return Mono.just(List.of());
			});
	}

	private Mono<Integer> settle(String lease, Batch batch, List<String> confirmed) {
		Map<String, ReactiveAuditQueue.Result> decisions = batch.decisions();
		for (String eventId : confirmed) {
			String id = batch.streamIds().get(eventId);
			if (id == null || decisions.put(id, Result.ACK) != Result.RETRY) {
				return Mono.error(new IllegalStateException("审计中心返回了未知或重复的确认"));
			}
		}
		if (confirmed.size() < decisions.size()) {
			this.errors.increment();
			log.warn("AUDIT_UNCONFIRMED source={} count={}", this.queue.source(), decisions.size() - confirmed.size());
		}

		return this.queue.settle(lease, decisions)
			.map(dead -> {
				if (dead > 0) {
					log.error("AUDIT_DEAD_LETTER source={} count={}", this.queue.source(), dead);
				}
				return confirmed.size();
			});
	}

	private record Batch(List<AuditEvent> events, Map<String, String> streamIds, Map<String, Result> decisions) {
	}
}
