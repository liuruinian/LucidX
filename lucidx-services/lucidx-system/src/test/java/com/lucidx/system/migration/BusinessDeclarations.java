package com.lucidx.system.migration;
import java.util.List;

import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

import com.lucidx.common.permission.BusinessResources;

/**
 * 用独立于 SQL 的编译期注册表验证每个业务域的版本、字段和资源。
 */
final class BusinessDeclarations {
    private BusinessDeclarations() {
    }

    static List<BusinessResources> catalog() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(BusinessResources.class));
        return scanner.findCandidateComponents("com.lucidx.system.infrastructure.config").stream()
            .map(candidate -> ClassUtils.resolveClassName(candidate.getBeanClassName(), BusinessDeclarations.class.getClassLoader()))
            .map(type -> type.asSubclass(BusinessResources.class))
            .map(type -> BeanUtils.instantiateClass(type, BusinessResources.class))
            .toList();
    }
}
