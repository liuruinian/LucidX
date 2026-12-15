package com.lucidx.common.logging.mdc;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.LxTenant;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * MDC 上下文工具：统一 traceId / tenantCode 两个键的读写与跨线程传递。
 *
 * <p>为什么要有这层封装：键名一旦在某个地方写成 {@code tenant}、另一个地方写 {@code tenantCode}，
 * 日志里就会出现「有的行有租户、有的行没有」，而这种缺失在排查时是致命的。所有键名都取自
 * {@link LxConstants}，业务代码不自己写字面量。</p>
 *
 * <p>传线程池时用 {@link #wrap(Runnable)} / {@link #wrap(Supplier)}：MDC 是 ThreadLocal，
 * 不显式传递时异步日志会丢失上下文。</p>
 */
public final class LxMdcContext {

    private LxMdcContext() {
    }

    public static void putTenant(LxTenant tenant) {
        if (tenant == null || tenant.tenantCode() == null || tenant.tenantCode().isBlank()) {
            clearTenant();
            return;
        }
        MDC.put(LxConstants.MDC_TENANT_CODE, tenant.tenantCode());
    }

    public static void clearTenant() {
        MDC.remove(LxConstants.MDC_TENANT_CODE);
    }

    public static void putTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            MDC.remove(LxConstants.MDC_TRACE_ID);
            return;
        }
        MDC.put(LxConstants.MDC_TRACE_ID, traceId);
    }

    public static void clear() {
        MDC.remove(LxConstants.MDC_TRACE_ID);
        MDC.remove(LxConstants.MDC_TENANT_CODE);
    }

    /**
     * 当前上下文快照（只含非空值），用于跨线程恢复。
     */
    public static Map<String, String> snapshot() {
        Map<String, String> snapshot = new LinkedHashMap<>(2);
        putIfPresent(snapshot, LxConstants.MDC_TRACE_ID);
        putIfPresent(snapshot, LxConstants.MDC_TENANT_CODE);
        return snapshot;
    }

    /**
     * 用快照覆盖当前 MDC；快照里没有的键会被清理，避免残留上一个请求的值。
     */
    public static void restore(Map<String, String> snapshot) {
        clear();
        if (snapshot != null) {
            snapshot.forEach(MDC::put);
        }
    }

    public static Runnable wrap(Runnable task) {
        Map<String, String> captured = snapshot();
        return () -> {
            Map<String, String> previous = snapshot();
            restore(captured);
            try {
                task.run();
            } finally {
                restore(previous);
            }
        };
    }

    public static <T> Supplier<T> wrap(Supplier<T> supplier) {
        Map<String, String> captured = snapshot();
        return () -> {
            Map<String, String> previous = snapshot();
            restore(captured);
            try {
                return supplier.get();
            } finally {
                restore(previous);
            }
        };
    }

    private static void putIfPresent(Map<String, String> target, String key) {
        String value = MDC.get(key);
        if (value != null && !value.isBlank()) {
            target.put(key, value);
        }
    }
}
