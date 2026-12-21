package com.lucidx.common.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.OutputStreamAppender;
import com.lucidx.common.logging.mdc.LxMdcContext;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 日志格式契约：默认格式必须让每一行都带上 traceId 与 tenantCode。
 *
 * <p>为什么用「读资源里的 pattern 再真渲染一行」而不是直接断言字符串字面量：
 * 这样一旦有人改动随包的 logback include，测试会立刻发现格式里丢了 MDC 字段。</p>
 */
@DisplayName("日志格式契约")
class LogLineContainsTenantCodeTest {

    private static final Pattern PATTERN_PROPERTY =
        Pattern.compile("name=\"LX_MDC_PATTERN\"\\s+value=\"([^\"]*)\"");

    @Test
    @DisplayName("默认格式渲染出的日志行同时包含 traceId 与 tenantCode")
    void renderedLineShouldContainTraceIdAndTenantCode() throws Exception {
        String pattern = readMdcPattern();

        String line = renderOneLine(pattern);

        assertThat(line)
            .contains("traceId=trace-123")
            .contains("tenant=tenant-a")
            .contains("处理订单")
            .contains("lx.logging.contract");
    }

    @Test
    @DisplayName("JSON 结构化格式显式声明了两个 MDC 字段")
    void jsonIncludeShouldDeclareMdcKeys() throws Exception {
        String jsonInclude = readResource("lucidx-logback-json.xml");

        assertThat(jsonInclude)
            .contains("<includeMdcKeyName>traceId</includeMdcKeyName>")
            .contains("<includeMdcKeyName>tenantCode</includeMdcKeyName>")
            .contains("LogstashEncoder");
    }

    @Test
    void productionQueueIsBoundedAndNeverSilentlyDiscardsAuditWarnings() throws Exception {
        String json = readResource("lucidx-logback-json.xml");

        assertThat(json).contains(
            "ch.qos.logback.classic.AsyncAppender",
            "<queueSize>2048</queueSize>",
            "<discardingThreshold>0</discardingThreshold>",
            "<neverBlock>false</neverBlock>",
            "<maxFlushTime>0</maxFlushTime>"
        );
    }

    private String renderOneLine(String pattern) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger logger = context.getLogger("lx.logging.contract");
        Level previousLevel = logger.getLevel();
        boolean previousAdditive = logger.isAdditive();

        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern(pattern);
        encoder.start();

        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        OutputStreamAppender<ILoggingEvent> appender = new OutputStreamAppender<>();
        appender.setContext(context);
        appender.setEncoder(encoder);
        appender.setOutputStream(output);
        appender.start();

        logger.addAppender(appender);
        logger.setLevel(Level.INFO);
        logger.setAdditive(false);
        try {
            LxMdcContext.putTraceId("trace-123");
            LxMdcContext.putTenant(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
            logger.info("处理订单");
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(previousLevel);
            logger.setAdditive(previousAdditive);
            LxMdcContext.clear();
            appender.stop();
            encoder.stop();
        }

        return output.toString(StandardCharsets.UTF_8);
    }

    private String readMdcPattern() throws Exception {
        String include = readResource("lucidx-logback-include.xml");
        Matcher matcher = PATTERN_PROPERTY.matcher(include);
        assertThat(matcher.find()).as("include 中必须定义 LX_MDC_PATTERN").isTrue();
        return matcher.group(1);
    }

    private String readResource(String name) throws Exception {
        return StreamUtils.copyToString(new ClassPathResource(name).getInputStream(), StandardCharsets.UTF_8);
    }
}
