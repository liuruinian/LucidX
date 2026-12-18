package com.lucidx.common.core.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("链路上下文")
class TraceContextTest {

    @AfterEach
    void tearDown() {
        TraceContext.clear();
    }

    @Test
    @DisplayName("设置后可读取，清理后为空")
    void setGetAndClear() {
        TraceContext.set("trace-1");
        assertThat(TraceContext.get()).isEqualTo("trace-1");

        TraceContext.clear();
        assertThat(TraceContext.get()).isNull();
    }

    @Test
    @DisplayName("装饰后的任务在子线程中拿到父线程 traceId")
    void wrappedTaskShouldInheritTraceId() throws Exception {
        TraceContext.set("trace-async");
        AtomicReference<String> captured = new AtomicReference<>();

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            pool.submit(TraceContext.wrap(() -> captured.set(TraceContext.get())))
                .get(5, TimeUnit.SECONDS);
        }

        assertThat(captured.get()).isEqualTo("trace-async");
    }

    @Test
    @DisplayName("装饰任务执行结束后恢复子线程原有值，不污染线程池")
    void wrappedTaskShouldRestorePreviousValue() throws Exception {
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            // 先在池线程上留下旧值
            pool.submit(() -> TraceContext.set("pool-old")).get(5, TimeUnit.SECONDS);

            TraceContext.set("parent-new");
            pool.submit(TraceContext.wrap(() -> {
            })).get(5, TimeUnit.SECONDS);

            String afterRun = pool.submit(TraceContext::get).get(5, TimeUnit.SECONDS);
            assertThat(afterRun).isEqualTo("pool-old");
        }
    }

    @Test
    @DisplayName("未装饰时异步任务不会自动继承 traceId（避免线程池串链路）")
    void shouldNotInheritWithoutWrapping() throws Exception {
        TraceContext.set("trace-cf");

        try (var pool = Executors.newFixedThreadPool(1)) {
            String value = pool.submit((java.util.concurrent.Callable<String>) TraceContext::get)
                .get(5, TimeUnit.SECONDS);
            assertThat(value).isNull();
        }
    }
}
