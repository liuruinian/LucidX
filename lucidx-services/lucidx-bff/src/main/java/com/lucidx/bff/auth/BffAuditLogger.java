package com.lucidx.bff.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class BffAuditLogger {

    private static final Logger log = LoggerFactory.getLogger("LUCIDX_AUTH_AUDIT");
    private final BffRequestService requestService;

    public BffAuditLogger(BffRequestService requestService) {
        this.requestService = requestService;
    }

    public void record(String event, String tenantCode, String username, String userId,
                       String ip, String userAgent, String result, String traceId) {
        log.info("AUTH_EVENT event={} tenant={} user={} userId={} ipHash={} uaHash={} result={} traceId={}",
                event,
                tenantCode == null || tenantCode.isBlank() ? "-" : tenantCode,
                requestService.maskUsername(username),
                userId == null ? "-" : userId,
                BffTokens.sha256(ip),
                BffTokens.sha256(userAgent),
                result,
                traceId == null ? "-" : traceId);
    }
}
