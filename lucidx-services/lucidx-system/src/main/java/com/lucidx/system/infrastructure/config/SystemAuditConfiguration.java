package com.lucidx.system.infrastructure.config;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.AuditGateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@Configuration(proxyBeanMethods = false)
public class SystemAuditConfiguration {
	@Bean
	public AuditEventSink systemAuditEventSink(AuditGateway gateway) {
		return gateway::appendOutbox;
	}

	@Bean
	public AuditActorProvider systemAuditActorProvider() {
		return () -> {
			LxTenant tenant = TenantContextHolder.getOrNull();
			Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
			String actor = authentication instanceof JwtAuthenticationToken jwt && jwt.isAuthenticated()
				&& AuditEvent.positiveId(jwt.getToken().getSubject()) ? jwt.getToken().getSubject() : null;
			String actingBy = tenant != null && AuditEvent.positiveId(tenant.actingBy()) ? tenant.actingBy() : null;
			return new AuditActor(tenant == null ? null : tenant.tenantId(),
					actor == null ? AuditEvent.Kind.UNKNOWN : AuditEvent.Kind.USER,
				actor, actingBy, AuditEvent.trace(TraceContext.get()));
		};
	}

	@Bean
	public Object systemAuditPersistenceRequired(AuditAspect aspect) {
		return new Object();
	}
}
