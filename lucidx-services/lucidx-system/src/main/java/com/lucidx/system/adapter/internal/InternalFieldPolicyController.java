package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemoteFieldPolicyService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 由既有内部令牌过滤器保护，不经浏览器代理开放。
 */
@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/field-policy")
public class InternalFieldPolicyController implements RemoteFieldPolicyService {
    private final FieldPolicyQueryService queries;

    public InternalFieldPolicyController(FieldPolicyQueryService queries) {
        this.queries = queries;
    }

    @Override
    @GetMapping("/snapshot")
    public R<FieldPolicySnapshot> loadSnapshot(@RequestParam("tenantId") Long tenantId, @RequestParam("userId") Long userId,
                                               @RequestParam("sessionVersion") Long sessionVersion, @RequestParam("operation") String operation) {
        return R.ok(queries.snapshot(tenantId, userId, sessionVersion, operation));
    }
}
