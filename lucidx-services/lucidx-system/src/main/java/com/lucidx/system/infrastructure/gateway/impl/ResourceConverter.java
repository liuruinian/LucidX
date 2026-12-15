package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.infrastructure.dataobject.ResourceDO;

/**
 * 资源领域对象与数据对象互转。
 */
final class ResourceConverter {

    private ResourceConverter() {
    }

    static ResourceDO toDataObject(Resource resource) {
        ResourceDO dataObject = new ResourceDO();
        dataObject.setId(resource.getId());
        dataObject.setParentId(resource.getParentId());
        dataObject.setResourceType(resource.getResourceType());
        dataObject.setScope(resource.getScope());
        dataObject.setResourceCode(resource.getResourceCode());
        dataObject.setResourceName(resource.getResourceName());
        dataObject.setPerms(resource.getPerms());
        dataObject.setRoutePath(resource.getRoutePath());
        dataObject.setComponent(resource.getComponent());
        dataObject.setIcon(resource.getIcon());
        dataObject.setSortNo(resource.getSortNo());
        dataObject.setVisible(resource.isVisible());
        dataObject.setHttpMethod(resource.getHttpMethod());
        dataObject.setApiPattern(resource.getApiPattern());
        dataObject.setStatus(resource.getStatus());
        return dataObject;
    }

    static Resource toDomain(ResourceDO dataObject) {
        return Resource.restore(
                dataObject.getId(),
                dataObject.getParentId(),
                dataObject.getResourceType(),
                dataObject.getScope(),
                dataObject.getResourceCode(),
                dataObject.getResourceName(),
                dataObject.getPerms(),
                dataObject.getRoutePath(),
                dataObject.getComponent(),
                dataObject.getIcon(),
                dataObject.getSortNo() == null ? 0 : dataObject.getSortNo(),
                Boolean.TRUE.equals(dataObject.getVisible()),
                dataObject.getHttpMethod(),
                dataObject.getApiPattern(),
                dataObject.getStatus());
    }
}
