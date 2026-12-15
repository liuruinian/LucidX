package com.lucidx.common.core.context;

/**
 * 链路上下文：traceId 的 ThreadLocal 承载，供 TraceIdFilter / 日志 MDC / 响应体回填共用。
 *
 * <p>异步线程不自动继承，需要显式传递时使用 {@link #wrap(Runnable)}。</p>
 */
public final class TraceContext {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void set(String traceId) {
        HOLDER.set(traceId);
    }

    public static String get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 装饰 Runnable，使子线程执行期间持有父线程的 traceId，执行结束后恢复子线程原有值。
     */
    public static Runnable wrap(Runnable task) {
        String captured = HOLDER.get();
        return () -> {
            String previous = HOLDER.get();
            HOLDER.set(captured);
            try {
                task.run();
            } finally {
                if (previous == null) {
                    HOLDER.remove();
                } else {
                    HOLDER.set(previous);
                }
            }
        };
    }
}
