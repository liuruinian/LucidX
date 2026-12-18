package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.*;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;

/**
 * API-Key 写用例。
 */
public interface ApiKeyCommandService {

    ApiKeySecretVO create(ApiKeyCreateCmd cmd);

    void update(ApiKeyUpdateCmd cmd);

    void delete(long id);

    ApiKeySecretVO rotateSecret(long id);

    void bind(long id, ApiKeyBindCmd cmd);

    void unbind(long id);

    void changeStatus(long id, ApiKeyStatusCmd cmd);

    ApiKeySyncResultVO saveRoutes(long id, ApiKeyAuthorizeCmd cmd);

    ApiKeySyncResultVO sync(long id);
}
