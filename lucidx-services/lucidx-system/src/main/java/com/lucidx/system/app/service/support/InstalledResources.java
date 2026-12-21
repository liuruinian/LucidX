package com.lucidx.system.app.service.support;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;

/**
 * 可选模块在独立目录下注册一个菜单及其按钮、接口。卸载后仍保留数据库里的授权配置，
 * 仅从令牌与导航移除未安装的菜单树，重新加载时校验菜单编号和权限前缀。
 */
@Component
public class InstalledResources {
    private static final String ROOT = "extension:";

    private final ResourceGateway resources;

    private final Map<Long, String> enabled = new HashMap<>();

    public InstalledResources(ResourceGateway resources, List<BusinessResources> installations) {
        this.resources = resources;
        for (var installation : installations) {
            enabled.put(installation.menuId(), installation.prefix());
        }
    }

    public List<Resource> activeModules() {
        var all = resources.findAllNodes();
        Map<Long, String> directories = new HashMap<>();
        for (var node : all) {
            if (node.isDir() && node.getResourceCode().startsWith(ROOT)) {
                String name = node.getResourceCode().substring(ROOT.length());
                directories.put(node.getId(), "system:" + name);
            }
        }
        if (directories.isEmpty()) {
            return all;
        }

        var disabled = new HashSet<Long>();
        for (var node : all) {
            String prefix = directories.get(node.getParentId());
            if (prefix != null && (!prefix.equals(enabled.get(node.getId())) || !node.isMenu())) {
                disabled.add(node.getId());
            }
        }
        return all.stream()
            .filter(node -> !disabled.contains(node.getId()) && !disabled.contains(node.getParentId()))
            .toList();
    }
}
