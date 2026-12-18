package com.lucidx.system.app.service;

import com.lucidx.common.permission.FieldPolicySnapshot;

public interface FieldPolicyQueryService {
    FieldPolicySnapshot snapshot(long tenantId, long userId, long version, String operation);
}