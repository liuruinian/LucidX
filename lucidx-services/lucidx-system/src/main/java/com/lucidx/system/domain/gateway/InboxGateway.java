package com.lucidx.system.domain.gateway;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.InboxMessage;

public interface InboxGateway {
    PageResult<InboxMessage> page(long recipient, PageQuery query);

    void markRead(long id, long recipient);
}
