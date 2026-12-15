package com.lucidx.common.logging.mdc;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("MDC 上下文")
class LxMdcContextTest {

    @AfterEach
    void tearDown() {
        LxMdcContext.clear();
    }

    @Test
    @DisplayName("写入后能从 MDC 直接读到，且键名与日志格式约定一致")
    void shouldUseAgreedKeys() {
        LxMdcContext.putTraceId("trace-1");
        LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));

        assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).isEqualTo("trace-1");
        assertThat(MDC.get(LxConstants.MDC_TENANT_CODE)).isEqualTo("tenant-a");
    }

    @Test
    @DisplayName("清空后不残留，避免线程池串上下文")
    void shouldClearAllKeys() {
        LxMdcContext.putTraceId("trace-1");
        LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));

        LxMdcContext.clear();

        assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(LxConstants.MDC_TENANT_CODE)).isNull();
    }

    @Test
    @DisplayName("快照只包含非空键，恢复时清理多余键")
    void snapshotShouldOnlyContainPresentKeys() {
        LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
        Map<String, String> snapshot = LxMdcContext.snapshot();

        assertThat(snapshot).containsOnlyKeys(LxConstants.MDC_TENANT_CODE);

        LxMdcContext.putTraceId("stale");
        LxMdcContext.restore(snapshot);

        assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).as("恢复快照时必须清掉快照外的键").isNull();
        assertThat(MDC.get(LxConstants.MDC_TENANT_CODE)).isEqualTo("tenant-a");
    }

    @Test
    @DisplayName("wrap 让线程池中的日志仍带 traceId 与 tenantCode")
    void wrapShouldPropagateContext() throws Exception {
        LxMdcContext.putTraceId("trace-async");
        LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
        AtomicReference<String> captured = new AtomicReference<>();

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            pool.submit(LxMdcContext.wrap(() -> captured.set(
                            MDC.get(LxConstants.MDC_TRACE_ID) + "|" + MDC.get(LxConstants.MDC_TENANT_CODE))))
                    .get(5, TimeUnit.SECONDS);
        }

        assertThat(captured.get()).isEqualTo("trace-async|tenant-a");
    }

    @Test
    @DisplayName("空租户或空 traceId 等同于清理，不写入空串")
    void blankValuesShouldBeTreatedAsAbsent() {
        LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
        LxMdcContext.putTenant(null);
        LxMdcContext.putTraceId(" ");

        assertThat(MDC.get(LxConstants.MDC_TENANT_CODE)).isNull();
        assertThat(MDC.get(LxConstants.MDC_TRACE_ID)).isNull();
    }
}
