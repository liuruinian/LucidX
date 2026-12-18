package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemoteDataScopeService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.system.app.service.DataScopeQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 受现有内部路径及内部令牌过滤器保护，不对浏览器开放。
 */
@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/data-scope")
public class InternalDataScopeController implements RemoteDataScopeService {
    private final DataScopeQueryService queries;

    public InternalDataScopeController(DataScopeQueryService queries) {
        this.queries = queries;
    }

    @Override
    @GetMapping("/snapshot")
    public R<DataScopePolicy> loadSnapshot(@RequestParam("tenantId") Long tenantId,
                                           @RequestParam("userId") Long userId,
                                           @RequestParam("sessionVersion") Long sessionVersion,
                                           @RequestParam("permission") String permission) {
        return R.ok(queries.snapshot(tenantId, userId, sessionVersion, permission));
    }
}
