package com.lucidx.common.tenant;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

/**
 * 租户上下文：ThreadLocal 承载 {@link LxTenant}，并提供跨线程的显式传递装饰。
 *
 * <p>为什么不用 {@link InheritableThreadLocal}：线程池复用线程，继承来的值会串到后来完全无关的请求上，
 * 造成「A 租户的请求读到 B 租户数据」这类最严重的数据事故。因此子线程必须显式用 {@code wrap} 装饰，
 * 执行完立即恢复。</p>
 *
 * <p>过滤器链保证：进入业务代码前一定已 set，退出时一定 clear（filter 的 finally 里调用）。</p>
 */
public final class TenantContextHolder {

    private static final ThreadLocal<LxTenant> HOLDER = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static void set(LxTenant tenant) {
        if (tenant == null) {
            HOLDER.remove();
            return;
        }
        HOLDER.set(tenant);
    }

    /**
     * 取当前租户；不存在直接失败——拿到空上下文继续执行只会读写到错误的数据。
     */
    public static LxTenant require() {
        LxTenant tenant = HOLDER.get();
        if (tenant == null) {
            throw new ServiceException(ErrorCode.TENANT_REQUIRED, "当前线程没有租户上下文，请确认 TenantContextFilter 已生效");
        }
        return tenant;
    }

    public static LxTenant getOrNull() {
        return HOLDER.get();
    }

    public static Long tenantId() {
        return require().tenantId();
    }

    public static String tenantCode() {
        return require().tenantCode();
    }

    public static boolean isPlatformWide() {
        LxTenant tenant = HOLDER.get();
        return tenant != null && tenant.platformWide();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 在指定租户身份下执行，结束后恢复调用前的上下文。
     */
    public static <T> T callWith(LxTenant tenant, Supplier<T> action) {
        LxTenant previous = HOLDER.get();
        HOLDER.set(tenant);
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static void runWith(LxTenant tenant, Runnable action) {
        callWith(tenant, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 装饰 Runnable：子线程执行期间持有父线程的租户上下文，结束后恢复子线程原有值。
     */
    public static Runnable wrap(Runnable task) {
        LxTenant captured = HOLDER.get();
        return () -> callWith(captured, () -> {
            task.run();
            return null;
        });
    }

    /**
     * 装饰 Callable，用于 {@code ExecutorService.submit}。
     */
    public static <T> Callable<T> wrap(Callable<T> task) {
        LxTenant captured = HOLDER.get();
        return () -> callWith(captured, () -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /**
     * 装饰 Supplier，用于 CompletableFuture / 流式处理。
     */
    public static <T> Supplier<T> wrap(Supplier<T> supplier) {
        LxTenant captured = HOLDER.get();
        return () -> callWith(captured, supplier);
    }

    private static void restore(LxTenant previous) {
        if (previous == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(previous);
        }
    }
}
