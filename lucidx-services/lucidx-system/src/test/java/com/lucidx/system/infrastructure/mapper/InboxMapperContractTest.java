package com.lucidx.system.infrastructure.mapper;

import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InboxMapperContractTest {

	@Test
	void channelStatusesShouldUseGroupedAggregatesInsteadOfCorrelatedScans() throws Exception {
		String sql = String.join("\n", InboxMapper.class.getMethod("channelStatuses", long.class)
			.getAnnotation(Select.class).value());

		assertThat(sql).contains("group by tenant_id, channel").doesNotContain("(select count(*)");
	}
}
