package com.lucidx.system.app.service.support;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 产品包资源选择校验。
 *
 * <p>产品包菜单树展示并可勾选全部企业可用资源（DIR / MENU / BUTTON / API）；
 * 保存的是管理员勾选后的显式资源快照（前端节点联动负责级联勾选）。
 * 后端只做边界校验：非空、节点存在、全部为 scope=T、数量不超过 2000；
 * 平台专属资源（scope=P）及其子树不进入企业套餐，显式选择 P 直接拒绝。</p>
 */
@Component
public class PackageResourceClosureService {

    static final int MAX_RESOURCES_PER_PACKAGE = 2000;

    private final ResourceGateway resourceGateway;

    public PackageResourceClosureService(ResourceGateway resourceGateway) {
        this.resourceGateway = resourceGateway;
    }

    public LinkedHashSet<Long> resolveSelected(Collection<Long> selectedIds) {
        if (selectedIds == null || selectedIds.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "请至少选择一个资源");
        }
        List<Resource> nodes = resourceGateway.findAllNodes();
        Map<Long, Resource> byId = new LinkedHashMap<>();
        for (Resource node : nodes) {
            byId.put(node.getId(), node);
        }

        LinkedHashSet<Long> selected = new LinkedHashSet<>();
        for (Long selectedId : selectedIds) {
            if (selectedId == null || !byId.containsKey(selectedId)) {
                throw new ServiceException(ErrorCode.PARAM_INVALID, "资源不存在: " + selectedId);
            }
            Resource node = byId.get(selectedId);
            if (node.platformOnly()) {
                throw new ServiceException(ErrorCode.OPERATION_REJECTED, "平台专属资源不能加入企业套餐");
            }
            selected.add(selectedId);
        }
        if (selected.size() > MAX_RESOURCES_PER_PACKAGE) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "产品包资源数超过上限 " + MAX_RESOURCES_PER_PACKAGE + "，请检查资源树粒度");
        }
        return selected;
    }
}
