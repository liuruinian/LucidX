package com.lucidx.common.audit.autoconfigure;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.TenantContextHolder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

@AutoConfiguration(afterName = {
    "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
    "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
})
@ConditionalOnProperty(prefix = "lucidx.audit", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(AuditProperties.class)
@EnableAspectJAutoProxy
public class AuditAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public AuditActorProvider lxAuditActorProvider() {
        return () -> {
            var tenant = TenantContextHolder.getOrNull();
            return AuditActor.unknown(tenant == null ? null : tenant.tenantId());
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public AuditEventSink lxAuditEventSink() {
        return event -> {
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "未配置审计持久发送源");
        };
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(PlatformTransactionManager.class)
    public AuditAspect lxAuditAspect(PlatformTransactionManager transactions, ObjectProvider<AuditEventSink> sink,
                                     ObjectProvider<AuditActorProvider> actors, ObjectProvider<Clock> clocks) {
        return new AuditAspect(transactions, event -> sink.getObject().append(event), () -> actors.getObject().currentActor(),
            clocks.getIfAvailable(Clock::systemUTC));
    }
}
