package com.lucidx.system.app.service;

import com.lucidx.common.permission.DataScopePolicy;

public interface DataScopeQueryService {
    DataScopePolicy snapshot(long tenantId, long userId, long sessionVersion, String permission);
}