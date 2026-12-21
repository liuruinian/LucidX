package com.lucidx.rule.adapter.web;
import java.util.List;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.rule.app.RuleService;

@RestController
@RequestMapping("/system/rule")
public class RuleController {
    private final RuleService rules;

    public RuleController(RuleService rules) {
        this.rules = rules;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:rule:design')")
    public R<Long> publish(@Valid @RequestBody RuleService.Definition design) {
        return R.ok(rules.publish(design));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:rule:list')")
    public R<List<RuleService.Published>> list() {
        return R.ok(rules.list());
    }

    @PostMapping("/trial")
    @PreAuthorize("hasAuthority('system:rule:design') and hasAuthority('system:rule:execute')")
    public R<RuleService.Outcome> trial(@Valid @RequestBody RuleService.Trial trial) {
        return R.ok(rules.trial(trial));
    }

    @PostMapping("/{id}/evaluate")
    @PreAuthorize("hasAuthority('system:rule:list') and hasAuthority('system:rule:execute')")
    public R<RuleService.Outcome> evaluate(@PathVariable long id, @Valid @RequestBody RuleService.Evaluation input) {
        return R.ok(rules.evaluate(id, input));
    }
}
