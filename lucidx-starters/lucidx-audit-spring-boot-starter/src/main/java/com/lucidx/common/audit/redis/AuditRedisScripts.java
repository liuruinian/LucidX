package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;

/**
 * 单队列单 hash tag，Lua 检查容量并追加；不使用 TTL 或 MAXLEN 静默裁掉未确认事件。
 */
public final class AuditRedisScripts {
    static final DefaultRedisScript<String> APPEND = new DefaultRedisScript<>(
        "if redis.call('XLEN',KEYS[1])>=tonumber(ARGV[2]) then return nil end; return redis.call('XADD',KEYS[1],'*','event',ARGV[1])", String.class);
    @SuppressWarnings("rawtypes")
    static final DefaultRedisScript<List> PENDING = new DefaultRedisScript<>(
        "local r=redis.call('XRANGE',KEYS[1],'-','+','COUNT',50);local o={};for _,v in ipairs(r) do table.insert(o,v[1]);table.insert(o,v[2][2]);end;return o", List.class);
    static final DefaultRedisScript<Long> REMOVE = new DefaultRedisScript<>("return redis.call('XDEL',KEYS[1],ARGV[1])", Long.class);

    private AuditRedisScripts() {
    }

    public static String key(AuditEvent.Source source) {
        return "lx:{audit-" + source.name() + "}:pending";
    }

    static void validate(AuditProperties properties, AuditEvent event) {
        if (!properties.isDurabilityConfirmed())
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Redis 审计持久化未确认，请配置 AOF 后启用");
        if (properties.getSource() == AuditEvent.Source.SYSTEM || event.source() != properties.getSource())
            throw new ServiceException(ErrorCode.FORBIDDEN, "审计发送源不匹配");
    }

    static ServiceException unavailable() {
        return new ServiceException(ErrorCode.SYSTEM_ERROR, "审计发送源写入失败或队列已满，请检查持久化与告警");
    }
}
