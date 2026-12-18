package com.lucidx.system.domain.service;

import com.lucidx.system.domain.model.entity.ResourceRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 授权写时展开：把勾选的节点扩展成「自身 + 全部子孙」的闭包。
 *
 * <p>为什么在写入时展开而不是运行时递归：只存父节点的话，菜单下后来新增的删除按钮会被
 * 历史角色自动继承——"菜单加了个删除按钮，所有历史角色突然都能删数据"（设计 2.6）。
 * 展开后授权是一份显式快照，不静默扩权。</p>
 *
 * <p>纯函数、无 Spring 依赖：这是本域最值得单测的逻辑，不能藏在 Service 里靠集成测试覆盖。</p>
 */
public final class ResourceTreeExpander {

    private ResourceTreeExpander() {
    }

    /**
     * @param all         整棵资源树（可含禁用节点，禁用的仍会被展开，避免授权后菜单突然消失）
     * @param selectedIds 用户勾选的节点；不存在的 ID 被忽略
     * @return 闭包，保持插入顺序，便于日志与差集展示
     */
    public static Set<Long> expand(Collection<ResourceRef> all, Collection<Long> selectedIds) {
        Set<Long> result = new LinkedHashSet<>();
        if (all == null || all.isEmpty() || selectedIds == null || selectedIds.isEmpty()) {
            return result;
        }
        Map<Long, ResourceRef> byId = new HashMap<>(all.size());
        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (ResourceRef node : all) {
            byId.put(node.id(), node);
            childrenByParent.computeIfAbsent(node.parentId(), key -> new ArrayList<>()).add(node.id());
        }

        Deque<Long> pending = new ArrayDeque<>();
        for (Long id : selectedIds) {
            if (id != null && byId.containsKey(id) && result.add(id)) {
                pending.add(id);
            }
        }
        while (!pending.isEmpty()) {
            Long current = pending.poll();
            for (Long child : childrenByParent.getOrDefault(current, List.of())) {
                if (result.add(child)) {
                    pending.add(child);
                }
            }
        }
        return result;
    }
}
