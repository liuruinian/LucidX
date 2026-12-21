package com.lucidx.system.domain.event;

/** 权限变更事务提交后撤掉本机旧条目，其他实例读取数据库版本判断有效性。 */
public record PolicyChanged(long tenantId) {
}
