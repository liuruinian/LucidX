package com.lucidx.common.core.util;

/**
 * 雪花 ID 生成器：41 位时间戳 + 10 位 workerId + 12 位序列号，单节点每毫秒 4096 个。
 *
 * <p>workerId 取值优先级：{@code -Dlucidx.worker-id} &gt; 环境变量 {@code LUCIDX_WORKER_ID} &gt; 进程 PID 哈希兜底。
 * 生产环境（多实例）必须显式配置 workerId，否则同机重启后存在极小概率重复。</p>
 *
 * <p>时钟回拨超过 5ms 直接失败：宁可拒绝写入，也不产生重复主键。</p>
 */
public final class IdGenerator {

    /**
     * 起始纪元：2025-01-01T00:00:00Z，决定了 41 位时间戳可用到 2094 年
     */
    private static final long EPOCH = 1735689600000L;

    private static final long WORKER_ID_BITS = 10L;
    private static final long SEQUENCE_BITS = 12L;
    private static final long MAX_WORKER_ID = ~(-1L << WORKER_ID_BITS);
    private static final long WORKER_ID = resolveWorkerId();
    private static final long SEQUENCE_MASK = ~(-1L << SEQUENCE_BITS);
    private static final long WORKER_ID_SHIFT = SEQUENCE_BITS;
    private static final long TIMESTAMP_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS;
    /**
     * 允许的回拨容忍窗口（毫秒）
     */
    private static final long MAX_BACKWARD_MS = 5L;
    private static long lastTimestamp = -1L;
    private static long sequence = 0L;

    private IdGenerator() {
    }

    public static synchronized long nextId() {
        long timestamp = System.currentTimeMillis();

        if (timestamp < lastTimestamp) {
            long offset = lastTimestamp - timestamp;
            if (offset > MAX_BACKWARD_MS) {
                throw new IllegalStateException("时钟回拨 " + offset + "ms，超出容忍窗口，拒绝生成 ID");
            }
            timestamp = waitUntil(lastTimestamp);
        }

        if (timestamp == lastTimestamp) {
            sequence = (sequence + 1) & SEQUENCE_MASK;
            if (sequence == 0) {
                timestamp = waitUntil(lastTimestamp + 1);
            }
        } else {
            sequence = 0L;
        }

        lastTimestamp = timestamp;
        return ((timestamp - EPOCH) << TIMESTAMP_SHIFT) | (WORKER_ID << WORKER_ID_SHIFT) | sequence;
    }

    public static String nextIdString() {
        return Long.toString(nextId());
    }

    public static long workerId() {
        return WORKER_ID;
    }

    private static long waitUntil(long targetTimestamp) {
        long timestamp = System.currentTimeMillis();
        while (timestamp < targetTimestamp) {
            Thread.onSpinWait();
            timestamp = System.currentTimeMillis();
        }
        return timestamp;
    }

    private static long resolveWorkerId() {
        String configured = System.getProperty("lucidx.worker-id");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("LUCIDX_WORKER_ID");
        }
        if (configured != null && !configured.isBlank()) {
            long value = Long.parseLong(configured.trim());
            if (value < 0 || value > MAX_WORKER_ID) {
                throw new IllegalArgumentException("lucidx.worker-id 必须在 [0, " + MAX_WORKER_ID + "] 之间，当前=" + value);
            }
            return value;
        }
        String userName = System.getProperty("user.name", "");
        long pid = ProcessHandle.current().pid();
        return Math.floorMod(userName.hashCode() * 31L + pid, MAX_WORKER_ID + 1);
    }
}
