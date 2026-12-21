package com.lucidx.common.audit.redis;

import java.util.List;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** 按来源分槽。待确认和死信共享容量，未确认事件不设置过期或长度裁剪。 */
public final class AuditRedisScripts {
	static final DefaultRedisScript<String> APPEND = new DefaultRedisScript<>("""
		local queued = redis.call('XLEN', KEYS[1]) + redis.call('XLEN', KEYS[2])
		if queued >= tonumber(ARGV[2]) then
		\s\sreturn nil
		end
		return redis.call('XADD', KEYS[1], '*', 'event', ARGV[1])
		""", String.class);

	static final DefaultRedisScript<String> ACQUIRE = new DefaultRedisScript<>("""
		if redis.call('EXISTS', KEYS[1]) == 1 then
		\s\sreturn nil
		end
		local epoch = redis.call('INCR', KEYS[2])
		local token = tostring(epoch) .. ':' .. ARGV[1]
		redis.call('SET', KEYS[1], token, 'PX', ARGV[2])
		return token
		""", String.class);

	static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
		if redis.call('GET', KEYS[1]) == ARGV[1] then
		\s\sreturn redis.call('DEL', KEYS[1])
		end
		return 0
		""", Long.class);

	@SuppressWarnings("rawtypes")
	static final DefaultRedisScript<List> PENDING = new DefaultRedisScript<>("""
		if ARGV[1] ~= '' and redis.call('GET', KEYS[2]) ~= ARGV[1] then
		\s\sreturn redis.error_reply('expired audit lease')
		end
		local rows = redis.call('XRANGE', KEYS[1], '-', '+', 'COUNT', ARGV[2])
		local result = {}
		for _, row in ipairs(rows) do
		\s\stable.insert(result, row[1])
		\s\stable.insert(result, row[2][2])
		end
		return result
		""", List.class);

	static final DefaultRedisScript<Long> SETTLE = script("settle.lua");

	static final DefaultRedisScript<Long> REPLAY = script("replay.lua");

	private AuditRedisScripts() {
	}

	private static DefaultRedisScript<Long> script(String name) {
		DefaultRedisScript<Long> script = new DefaultRedisScript<Long>();
		script.setLocation(new ClassPathResource("META-INF/lucidx/audit/" + name));
		script.setResultType(Long.class);
		return script;
	}

	public static String key(AuditEvent.Source source) {
		return "lx:{audit-" + source.name() + "}:pending";
	}

	static void validate(AuditProperties properties, AuditEvent event) {
		if (!properties.isDurabilityConfirmed()) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "Redis 审计持久化未确认，请配置 AOF 后启用");
		}
		if (properties.getSource() == AuditEvent.Source.SYSTEM || event.source() != properties.getSource()) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "审计发送源不匹配");
		}
	}

	static ServiceException unavailable() {
		return new ServiceException(ErrorCode.SYSTEM_ERROR, "审计发送源写入失败或队列已满，请检查持久化与告警");
	}
}
