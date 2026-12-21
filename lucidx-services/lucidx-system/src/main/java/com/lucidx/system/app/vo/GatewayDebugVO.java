package com.lucidx.system.app.vo;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

import lombok.Data;

/**
 * 请求调试响应 VO。
 */
@Data
public class GatewayDebugVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private int status;

	private long elapsedMs;

	private Map<String, List<String>> headers;

	private String body;

	@Override
	public String toString() {
		return "GatewayDebugVO[redacted]";
	}
}
