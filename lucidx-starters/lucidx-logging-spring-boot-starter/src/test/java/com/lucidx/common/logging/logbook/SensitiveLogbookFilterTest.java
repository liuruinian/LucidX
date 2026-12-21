package com.lucidx.common.logging.logbook;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.lucidx.common.logging.autoconfigure.LxLoggingAutoConfiguration;
import com.lucidx.common.logging.property.LxLoggingProperties;
import com.lucidx.common.permission.SensitiveLogSanitizer;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.zalando.logbook.servlet.LogbookFilter;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveLogbookFilterTest {
    @Test
    void nestedJsonAndSecretsAreHiddenRegardlessOfReadPermission() {
        var filter = new SensitiveLogbookFilter();
        String body = "{\"data\":[{\"email\":\"private@example.org\",\"mobile\":\"13800001234\",\"secret\":\"one-time-secret\",\"status\":\"ACTIVE\"}]}";
        assertThat(filter.filter("application/json", body)).contains("ACTIVE", "已隐藏")
            .doesNotContain("private@example.org", "13800001234", "one-time-secret");
        assertThat(filter.filter("text/csv", body)).isEqualTo(SensitiveLogSanitizer.HIDDEN);
        assertThat(filter.filter("application/json", "bad json")).isEqualTo(SensitiveLogSanitizer.HIDDEN);
        assertThat(filter.filter(null, body)).isEqualTo(SensitiveLogSanitizer.HIDDEN);
        assertThat(filter.filter("application/json", "x".repeat(1_048_577))).isEqualTo(SensitiveLogSanitizer.HIDDEN);
    }

    @Test
    void queryAndFormParametersAreRedactedWithoutChangingRequest() {
        var filter = new SensitiveLogbookFilter();
        String query = "email=private%40example.org&mobile=13800001234&keyword=private%40example.org&page=2";
        assertThat(filter.filter(query)).contains("page=2").doesNotContain("private", "13800001234");
        assertThat(filter.filter("application/x-www-form-urlencoded", query)).doesNotContain("private", "13800001234");
        assertThat(filter.filter("email=%not-hex")).isEqualTo(SensitiveLogSanitizer.HIDDEN);
        assertThat(filter.filter("")).isEmpty();
        assertThat(filter.filter((String) null)).isNull();
    }

    @Test
    void actualConfiguredLogbookWithBodiesDoesNotLogRawHttpFields() throws Exception {
        var properties = new LxLoggingProperties();
        properties.getLogbook().setIncludeBody(true);
        var logbook = new LxLoggingAutoConfiguration().logbook(properties);
        var filter = new LogbookFilter(logbook);
        Logger logger = (Logger) LoggerFactory.getLogger("org.zalando.logbook.Logbook");
        Level old = logger.getLevel();
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.setLevel(Level.TRACE);
        logger.addAppender(appender);
        try {
            var request = new MockHttpServletRequest("POST", "/system/user");
            request.setContentType("application/json");
            request.addHeader("Idempotency-Key", "provisioning-request-id");
            request.addHeader("X-CSRF-Token", "private-csrf");
            request.addHeader("X-Lx-Edge-Token", "isolated-edge-proof");
            request.addHeader("X-Consumer-Username", "private-consumer");
            request.addHeader("X-Credential-Identifier", "private-key-id");
            request.setContent("{\"email\":\"private@example.org\",\"password\":\"only-test-password\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> {
                res.setContentType("application/json");
                var httpResponse = (jakarta.servlet.http.HttpServletResponse) res;
                httpResponse.setHeader("Content-Disposition", "attachment; filename=private-attachment.txt");
                res.getWriter().write("""
                    {"email":"private@example.org","mobile":"13800001234","fileName":"private-title.txt",
                     "body":"private-content","subject":"private-subject","sha256":"private-hash",
                     "source":"business-rule-text","inputs":{"score":70219},"rows":[["private-ledger-cell"]]}
                    """);
            });
            String logs = appender.list.stream().map(ILoggingEvent::getFormattedMessage).collect(java.util.stream.Collectors.joining("\n"));
            assertThat(logs).contains("已隐藏").doesNotContain("private@example.org", "13800001234", "only-test-password");
            assertThat(logs).doesNotContain(
                "provisioning-request-id", "private-csrf", "private-content", "private-subject",
                "private-title.txt", "private-attachment.txt", "private-hash",
                "isolated-edge-proof", "private-consumer", "private-key-id",
                "business-rule-text", "70219", "private-ledger-cell"
            );
            assertThat(response.getContentAsString()).contains("private@example.org", "private-content", "private-title.txt");
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(old);
            appender.stop();
        }
    }
}
