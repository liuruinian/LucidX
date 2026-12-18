package com.lucidx.common.audit.autoconfigure;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

public class AuditRemoteSourceCondition implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String source = context.getEnvironment().getProperty("lucidx.audit.source", "SYSTEM");
        return "AUTH".equalsIgnoreCase(source) || "BFF".equalsIgnoreCase(source);
    }
}
