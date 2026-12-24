package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;

/**
 * API-Key 写用例。
 */
public interface ApiKeyCommandService {

	ApiKeySecretVO create(ApiKeyCreateCmd cmd);

	void update(ApiKeyUpdateCmd cmd);

	void delete(long id);

	void delete(long id, long expectedVersion);

	ApiKeySecretVO rotateSecret(long id);

	ApiKeySecretVO rotateSecret(long id, long expectedVersion);

	void bind(long id, ApiKeyBindCmd cmd);

	void unbind(long id);

	void unbind(long id, long expectedVersion);

	void changeStatus(long id, ApiKeyStatusCmd cmd);

	ApiKeySyncResultVO saveRoutes(long id, ApiKeyAuthorizeCmd cmd);

	ApiKeySyncResultVO sync(long id);
}
