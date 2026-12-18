package com.lucidx.system.domain.model.entity;

/**
 * 受控删除提示中的引用对象。
 */
public record OrganizationReference(String kind, Long id, String name) {
}
