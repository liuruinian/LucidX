package com.lucidx.system.app.assembler;

import com.lucidx.system.app.vo.ResourceVO;
import com.lucidx.system.domain.model.entity.Resource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 资源领域对象 → 视图对象，以及从扁平节点列表拼树。
 */
public final class ResourceAssembler {

    private ResourceAssembler() {
    }

    public static ResourceVO toVO(Resource resource) {
        ResourceVO vo = new ResourceVO();
        vo.setId(resource.getId());
        vo.setParentId(resource.getParentId());
        vo.setResourceType(resource.getResourceType());
        vo.setScope(resource.getScope());
        vo.setResourceCode(resource.getResourceCode());
        vo.setResourceName(resource.getResourceName());
        vo.setPerms(resource.getPerms());
        vo.setRoutePath(resource.getRoutePath());
        vo.setComponent(resource.getComponent());
        vo.setIcon(resource.getIcon());
        vo.setSortNo(resource.getSortNo());
        vo.setVisible(resource.isVisible());
        vo.setHttpMethod(resource.getHttpMethod());
        vo.setApiPattern(resource.getApiPattern());
        vo.setStatus(resource.getStatus());
        return vo;
    }

    /**
     * 把按 sortNo 排好序的扁平节点列表拼成树。
     *
     * <p>父节点不在列表里的节点（例如导航接口只取了 DIR/MENU、但子节点是 BUTTON）会被当作根丢掉——
     * 导航接口调用方应先过滤只保留 DIR/MENU 再拼树。</p>
     */
    public static List<ResourceVO> buildTree(List<Resource> nodes) {
        Map<Long, ResourceVO> byId = new LinkedHashMap<>();
        for (Resource node : nodes) {
            byId.put(node.getId(), toVO(node));
        }
        List<ResourceVO> roots = new ArrayList<>();
        for (Resource node : nodes) {
            ResourceVO vo = byId.get(node.getId());
            Long parentId = node.getParentId();
            if (parentId == null || parentId == 0L) {
                roots.add(vo);
                continue;
            }
            ResourceVO parent = byId.get(parentId);
            if (parent == null) {
                // 父节点被过滤掉（如导航只保留菜单）时，该节点不应成为根
                continue;
            }
            if (parent.getChildren() == null) {
                parent.setChildren(new ArrayList<>());
            }
            parent.getChildren().add(vo);
        }
        return roots;
    }
}
