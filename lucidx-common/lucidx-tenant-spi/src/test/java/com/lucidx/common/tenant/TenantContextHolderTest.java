package com.lucidx.common.tenant;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("租户上下文")
class TenantContextHolderTest {

    private static final LxTenant TENANT_A = LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L);

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("设置 → 读取 → 清理")
    void setGetAndClear() {
        TenantContextHolder.set(TENANT_A);

        assertThat(TenantContextHolder.tenantId()).isEqualTo(1L);
        assertThat(TenantContextHolder.tenantCode()).isEqualTo("tenant-a");

        TenantContextHolder.clear();

        assertThat(TenantContextHolder.getOrNull()).isNull();
    }

    @Test
    @DisplayName("没有上下文时 require 抛出 TENANT_REQUIRED，而不是返回 null")
    void requireShouldFailWhenMissing() {
        assertThatThrownBy(TenantContextHolder::require)
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.TENANT_REQUIRED.getCode());
    }

    @Test
    @DisplayName("set(null) 等价于清理，避免误把空身份写进线程")
    void setNullShouldClear() {
        TenantContextHolder.set(TENANT_A);
        TenantContextHolder.set(null);

        assertThat(TenantContextHolder.getOrNull()).isNull();
    }

    @Test
    @DisplayName("runWith 执行后恢复原上下文")
    void runWithShouldRestorePreviousContext() {
        TenantContextHolder.set(TENANT_A);
        LxTenant tenantB = LxTenant.of(2L, "tenant-b", IsolationMode.ROW, 3L);

        TenantContextHolder.runWith(tenantB, () -> assertThat(TenantContextHolder.tenantCode()).isEqualTo("tenant-b"));

        assertThat(TenantContextHolder.tenantCode()).isEqualTo("tenant-a");
    }

    @Test
    @DisplayName("wrap 让子线程拿到父线程租户，并在结束后清理")
    void wrapShouldPropagateToChildThread() throws Exception {
        TenantContextHolder.set(TENANT_A);
        AtomicReference<String> captured = new AtomicReference<>();

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            pool.submit(TenantContextHolder.wrap(() -> captured.set(TenantContextHolder.tenantCode())))
                    .get(5, TimeUnit.SECONDS);

            assertThat(captured.get()).isEqualTo("tenant-a");

            // 子线程执行结束后必须回到无上下文状态，否则线程池会串租户
            String after = pool.submit(() -> TenantContextHolder.getOrNull() == null ? "cleared" : "leaked")
                    .get(5, TimeUnit.SECONDS);
            assertThat(after).isEqualTo("cleared");
        }
    }

    @Test
    @DisplayName("wrap 的 Supplier 形态可用于 CompletableFuture")
    void wrapSupplierShouldWorkInCompletableFuture() {
        TenantContextHolder.set(TENANT_A);

        String code = java.util.concurrent.CompletableFuture
                .supplyAsync(TenantContextHolder.wrap((java.util.function.Supplier<String>) TenantContextHolder::tenantCode))
                .join();

        assertThat(code).isEqualTo("tenant-a");
    }

    @Test
    @DisplayName("平台全租户视图只读")
    void platformWideViewShouldBeReadOnly() {
        TenantContextHolder.set(LxTenant.platformWide(9L, "platform", 1L));

        assertThat(TenantContextHolder.isPlatformWide()).isTrue();
        assertThat(TenantContextHolder.require().allowsWrite()).isFalse();
    }
}
