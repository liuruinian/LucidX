package com.lucidx.system.app.vo;

import java.io.Serializable;

import lombok.Data;

/**
 * 创建或更新副本时一次性返回的明文 Secret。
 */
@Data
public class ApiKeySecretVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long id;

	private String appKey;

	private String secret;

	private String message;

	@Override
	public String toString() {
		return "ApiKeySecretVO[redacted]";
	}
}
