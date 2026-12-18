package com.lucidx.common.permission;

import java.util.Map;

/**
 * 只由服务端构造的字段访问元数据；接收请求的 DTO 不实现此接口。
 */
public interface FieldPolicyCarrier {
    Map<String, FieldAccess> fieldAccess();
}
