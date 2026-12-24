package com.lucidx.system.infrastructure.gateway.impl;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import com.lucidx.system.domain.gateway.DeveloperPortalReplayGateway;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 使用 PostgreSQL 主键冲突实现跨实例原子去重，只保存签名摘要。 */
@Component
public class JdbcDeveloperPortalReplayGateway implements DeveloperPortalReplayGateway {

	private final JdbcTemplate jdbc;

	public JdbcDeveloperPortalReplayGateway(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean claim(String replayKey, Instant expiresAt) {
		List<String> inserted = this.jdbc.queryForList("""
			insert into lx_sys_developer_replay(replay_key, expires_at)
			values (?, ?)
			on conflict (replay_key) do nothing
			returning replay_key
			""", String.class, replayKey, Timestamp.from(expiresAt));
		return inserted.size() == 1;
	}

	@Override
	public int purgeExpired() {
		return this.jdbc.update("""
			with expired as (
				select replay_key from lx_sys_developer_replay
				where expires_at <= statement_timestamp()
				order by expires_at
				limit 1000
				for update skip locked
			)
			delete from lx_sys_developer_replay r using expired e
			where r.replay_key = e.replay_key
			""");
	}
}
