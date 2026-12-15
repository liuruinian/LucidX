package com.lucidx.system.domain.model.entity;

/**
 * 资源树节点的只读投影。
 *
 * <p>写时展开只需要「父子关系 + 类型」，不需要菜单路径、图标等展示字段；
 * 用一个最小投影而不是整个资源实体，避免角色域被资源域的字段变更拖累。</p>
 *
 * @param id           资源主键
 * @param parentId     父节点，根为 0
 * @param resourceType DIR / MENU / BUTTON / API
 * @param status       ACTIVE / DISABLED
 */
public record ResourceRef(Long id, Long parentId, String resourceType, String status) {

    public boolean active() {
        return "ACTIVE".equalsIgnoreCase(status);
    }
}
