package com.lucidx.common.datascope;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.FieldMasker;
import com.lucidx.common.permission.FieldPolicyProvider;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.tenant.TenantContextHolder;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 应用服务、导出和异步结果的统一字段保护入口；不依赖 MVC、实体反射或持久化。
 */
public class FieldGuard {
    private final FieldPolicyProvider provider;

    public FieldGuard(FieldPolicyProvider provider) {
        this.provider = provider;
    }

    public FieldPolicySnapshot policy(String operation) {
        FieldPolicySnapshot result = provider.currentPolicy(operation);
        if (result == null || !operation.equals(result.operation())) throw denied("字段策略缺失或操作不匹配");
        if (result.fields().values().stream().anyMatch(FieldAccess::privileged)) {
            var tenant = TenantContextHolder.require();
            if (tenant.platformWide() || !tenant.tenantId().equals(result.tenantId())
                || !java.util.Objects.equals(tenant.sessionVersion(), result.sessionVersion())) {
                throw denied("字段策略主体、租户或版本不匹配");
            }
        }
        return result;
    }

    public void requireWritable(String operation, Collection<String> submittedFields) {
        if (submittedFields.isEmpty()) return;
        var policy = policy(operation);
        for (String field : submittedFields) {
            if (!policy.access(field).writable()) throw denied("无权修改受保护字段 " + field + "，请申请字段修改权限");
        }
    }

    public Map<String, Object> projectAtExecution(Map<String, ?> values, Collection<FieldDefinition> definitions, String operation) {
        return project(values, definitions, policy(operation));
    }

    public Map<String, Object> project(Map<String, ?> values, Collection<FieldDefinition> definitions, FieldPolicySnapshot policy) {
        Map<String, Object> output = new LinkedHashMap<>(values);
        for (var definition : definitions) {
            if (!values.containsKey(definition.name())) continue;
            var access = policy.access(definition.permissionPrefix());
            if (access.read() == FieldAccess.Read.HIDDEN) output.remove(definition.name());
            else output.put(definition.name(), FieldMasker.protect(values.get(definition.name()), access, definition.mask()));
        }
        return output;
    }

    private ServiceException denied(String message) {
        return new ServiceException(ErrorCode.FORBIDDEN, message);
    }
}
