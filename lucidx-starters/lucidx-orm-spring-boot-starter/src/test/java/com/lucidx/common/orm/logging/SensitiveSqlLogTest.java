package com.lucidx.common.orm.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveSqlLogTest {
    @Test
    void jdbcParameterRowsAndCauseMessagesAreNotLogged() {
        Logger logger = (Logger) LoggerFactory.getLogger("test.sensitive.sql");
        Level old = logger.getLevel();
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.setLevel(Level.TRACE);
        logger.addAppender(appender);
        try {
            var log = new SensitiveSqlLog("test.sensitive.sql");
            assertThat(log.isDebugEnabled()).isTrue();
            assertThat(log.isTraceEnabled()).isTrue();
            log.debug("==> Parameters: private@example.org(String), 13800001234(String)");
            log.trace("<== Row: private@example.org, 13800001234");
            log.debug("==> Preparing: select id from user where id=?");
            log.warn("email=private@example.org");
            log.error("email=private@example.org", new IllegalArgumentException("private@example.org"));
            log.error("failed for private@example.org");
            String logs = appender.list.stream().map(ILoggingEvent::getFormattedMessage).collect(java.util.stream.Collectors.joining("\n"));
            assertThat(logs).contains("已隐藏", "Preparing", "IllegalArgumentException").doesNotContain("private@example.org", "13800001234");
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(old);
            appender.stop();
        }
    }
}
