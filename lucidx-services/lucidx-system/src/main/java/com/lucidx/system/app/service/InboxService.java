package com.lucidx.system.app.service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.domain.gateway.InboxGateway;

@Service
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxService {
    private final InboxGateway messages;

    private final SaasAccess access;

    public InboxService(InboxGateway messages, SaasAccess access) {
        this.messages = messages;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public PageResult<InboxVO> page(PageQuery query) {
        long recipient = access.require("system:notification:list").userId();
        var page = messages.page(recipient, query);
        var rows = page.records().stream()
            .map(InboxVO::from)
            .toList();
        return PageResult.of(rows, page.total(), query);
    }

    @Transactional
    @Audited(operation = "system:notification:read", targetType = "NOTIFICATION")
    public void markRead(long id) {
        long recipient = access.require("system:notification:read").userId();
        messages.markRead(id, recipient);
    }
}
