package com.lucidx.system.infrastructure.gateway.impl;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.InboxGateway;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.infrastructure.mapper.InboxMapper;

@Component
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxGatewayImpl implements InboxGateway {
    private final InboxMapper mapper;

    public InboxGatewayImpl(InboxMapper mapper, LxDataScopeInnerInterceptor requiredInterceptor) {
        this.mapper = mapper;
    }

    @Override
    public PageResult<InboxMessage> page(long recipient, PageQuery query) {
        var result = mapper.page(new Page<>(query.getPageNum(), query.getPageSize()), recipient);
        return PageResult.of(result.getRecords(), result.getTotal(), query);
    }

    @Override
    public void markRead(long id, long recipient) {
        if (mapper.markRead(id, recipient, Long.toString(recipient)) != 1) {
            throw new ServiceException(ErrorCode.NOT_FOUND);
        }
    }
}
