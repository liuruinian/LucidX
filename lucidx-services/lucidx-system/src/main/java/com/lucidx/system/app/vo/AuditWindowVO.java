package com.lucidx.system.app.vo;

import java.util.List;

public record AuditWindowVO(List<AuditVO> records, String nextCursor) {
	public AuditWindowVO {
		records = List.copyOf(records);
	}
}
