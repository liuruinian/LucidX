package com.lucidx.rule.domain;
import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.lucidx.common.core.ServiceException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RuleProgramTest {
    @ParameterizedTest
    @CsvSource({
        ">,10.0001,YES",
        ">=,10,YES",
        "==,10.00,YES",
        "!=,10.000,NO",
        "<=,9.9999,YES",
        "<,10,NO"
    })
    void comparesDecimalsWithoutFloatingPointRounding(String symbol, String input, String expected) {
        var program = RuleProgram.compile("""
            start IF amount %s 10.000 THEN large ELSE small
            large RETURN YES
            small RETURN NO
            """.formatted(symbol));

        var outcome = program.evaluate(Map.of("amount", new BigDecimal(input)));
        assertThat(outcome.result()).isEqualTo(expected);
        assertThat(outcome.path()).containsExactly("start", expected.equals("YES") ? "large" : "small");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "start RETURN a\nstart RETURN b",
        "x RETURN OK",
        "start RETURN ok\nunused RETURN bad",
        "start IF amount < 1 THEN bad ELSE start\nbad RETURN NO",
        "start IF score > 99 THEN x ELSE y\nx RETURN YES",
        "start IF userId == 1 THEN stop ELSE stop\nstop RETURN YES",
        "start IF amount == 5e7 THEN ok ELSE ok\nok RETURN YES",
        "start RETURN ${bean.run()}",
        "start RETURN ok; DROP TABLE lx_sys_user",
        "start IF amount < 1 THEN sql(...) ELSE stop",
        "start RETURN SELECT * FROM secrets",
        "start IF amount == -4.12345 THEN ok ELSE ok\nok RETURN YES"
    })
    void rejectsInvalidOrExecutableContentAndUnsafeGraphs(String source) {
        assertThatThrownBy(() -> RuleProgram.compile(source)).isInstanceOf(ServiceException.class);
    }

    @Test
    void boundsNodeCountTextInputPrecisionAndMissingVariables() {
        String many = IntStream.range(0, 35)
            .mapToObj(index -> "step" + index + " RETURN end")
            .collect(Collectors.joining("\n"));
        assertThatThrownBy(() -> RuleProgram.compile(many)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> RuleProgram.compile("x".repeat(4097))).isInstanceOf(ServiceException.class);

        var program = RuleProgram.compile("start IF score > 50 THEN ok ELSE low\nok RETURN 通过\nlow RETURN 驳回");
        assertThatThrownBy(() -> program.evaluate(Map.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> program.evaluate(Map.of("score", new BigDecimal("1e200")))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> program.evaluate(Map.of("score", new BigDecimal("5.00001")))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> program.evaluate(Map.of("score", BigDecimal.ONE, "other", BigDecimal.ONE)))
            .isInstanceOf(ServiceException.class);
    }
}
