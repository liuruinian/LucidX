package com.lucidx.system.app.vo;

public record PostVO(Long id, Long organizationId, String postCode, String postName, Integer sortNo, String status,
			String revision) {
}
