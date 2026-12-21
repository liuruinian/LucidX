package com.lucidx.common.core.context;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 链路上下文：traceId 的 ThreadLocal 承载，供 TraceIdFilter / 日志 MDC / 响应体回填共用。
 *
 * <p>异步线程不自动继承，需要显式传递时使用 {@link #wrap(Runnable)}。</p>
 */
public final class TraceContext {
    /** Reactor Context 和 ServerWebExchange 的键，不能从同名 HTTP 头读取。 */
    public static final String TRACE_ATTRIBUTE = "lucidx.traceId";

    public static final String VERIFIED_TENANT_ATTRIBUTE = "lucidx.verifiedTenantCode";

    private static final Pattern SAFE = Pattern.compile("[a-zA-Z0-9_-]{1,64}");

    private static final Pattern W3C_ID = Pattern.compile("[0-9a-f]{32}");

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceContext() {
    }

    public static String generate() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public static boolean isSafe(String value) {
        return value != null && SAFE.matcher(value).matches();
    }

    public static boolean isW3cId(String value) {
        return value != null && W3C_ID.matcher(value).matches() && !"00000000000000000000000000000000".equals(value);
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
