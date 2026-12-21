package com.lucidx.rule.app;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.extension.ExtensionAccess;
import com.lucidx.rule.domain.RuleBook;
import com.lucidx.rule.domain.RuleProgram;

@Transactional
public class RuleService {
    private static final String LIST = "system:rule:list";

    private static final String DESIGN = "system:rule:design";

    private static final String EXECUTE = "system:rule:execute";

    private final ExtensionAccess access;

    private final RuleBook rules;

    public RuleService(ExtensionAccess access, RuleBook rules) {
        this.access = access;
        this.rules = rules;
    }

    @Audited(operation = DESIGN, targetType = "RULE", fromResult = true)
    public long publish(Definition design) {
        var user = access.creator(DESIGN);
        if (design.name() == null || !design.name().matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _.-]{0,59}")) {
            throw ServiceException.paramInvalid("规则名称无效");
        }
        RuleProgram.compile(design.source());
        long id = IdGenerator.nextId();
        rules.publish(new RuleBook.Rule(id, design.name(), design.source()), user.userId());
        return id;
    }

    @Audited(operation = LIST, targetType = "RULE", targetIndex = -1)
    public List<Published> list() {
        access.require(LIST);
        return rules.list().stream()
            .map(rule -> new Published(rule.id(), rule.name(), rule.source()))
            .toList();
    }

    @Audited(operation = EXECUTE, targetType = "RULE_TRIAL", targetIndex = -1)
    public Outcome trial(Trial trial) {
        access.require(DESIGN);
        access.require(EXECUTE);
        return evaluateSource(trial.source(), trial.inputs());
    }

    @Audited(operation = EXECUTE, targetType = "RULE")
    public Outcome evaluate(long id, Evaluation evaluation) {
        access.require(LIST);
        access.require(EXECUTE);
        var rule = rules.executable(id)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
        return evaluateSource(rule.source(), evaluation.inputs());
    }

    private Outcome evaluateSource(String source, Map<String, BigDecimal> inputs) {
        var decision = RuleProgram.compile(source).evaluate(inputs);
        return new Outcome(decision.result(), decision.path());
    }

    public record Definition(
        @NotBlank @Size(max = 60) String name,
        @NotBlank @Size(max = 4096) String source
    ) {
    }

    public record Trial(
        @NotBlank @Size(max = 4096) String source,
        @NotNull @Size(max = 3) Map<String, BigDecimal> inputs
    ) {
    }

    public record Evaluation(
        @NotNull @Size(max = 3) Map<String, BigDecimal> inputs
    ) {
    }

    public record Published(
        long id,
        String name,
        String source
    ) {
    }

    public record Outcome(
        String result,
        List<String> path
    ) {
    }
}
