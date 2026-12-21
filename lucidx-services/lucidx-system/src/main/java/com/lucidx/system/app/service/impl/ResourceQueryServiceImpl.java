package com.lucidx.system.app.service.impl;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.assembler.ResourceAssembler;
import com.lucidx.system.app.service.ResourceQueryService;
import com.lucidx.system.app.service.support.InstalledResources;
import com.lucidx.system.app.vo.ResourceVO;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.Tenant;

/**
 * 资源树读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class ResourceQueryServiceImpl implements ResourceQueryService {
    private final ResourceGateway resourceGateway;

    private final InstalledResources installations;

    private final TenantGateway tenantGateway;

    private final TenantResourceGateway tenantResourceGateway;

    public ResourceQueryServiceImpl(
        ResourceGateway resourceGateway,
        InstalledResources installations,
        TenantGateway tenantGateway,
        TenantResourceGateway tenantResourceGateway
    ) {
        this.resourceGateway = resourceGateway;
        this.installations = installations;
        this.tenantGateway = tenantGateway;
        this.tenantResourceGateway = tenantResourceGateway;
    }

    @Override
    public List<ResourceVO> tree() {
        return ResourceAssembler.buildTree(resourceGateway.findAllNodes());
    }

    @Override
    public List<ResourceVO> nav() {
        // 权限来自已验签的 JWT（Authentication authorities），运行时不查库（设计 2.7）
        Set<String> authorities = currentAuthorities();
        LxTenant tenant = TenantContextHolder.require();
        boolean platform = isPlatformTenant(tenant);
        // 平台租户是资源的管理者，不受权限池限制；企业租户必须同时落在池子里
        Set<Long> pool = platform ? Set.of() : tenantResourceGateway.findResourceIds(tenant.tenantId());

        List<Resource> all = installations.activeModules();
        Map<Long, Resource> byId = new LinkedHashMap<>();
        for (Resource node : all) {
            byId.put(node.getId(), node);
        }

        // 先筛出可见菜单：权限来自 JWT，企业租户还要同时落在权限池与 scope=T 里
        List<Resource> visibleMenus = all.stream()
            .filter(Resource::active)
            .filter(Resource::isVisible)
            .filter(Resource::isMenu)
            .filter(r -> r.getPerms() == null || authorities.contains(r.getPerms()))
            .filter(r -> platform || (!r.platformOnly() && pool.contains(r.getId())))
            .toList();

        // 再补上菜单的祖先目录：权限池里只有菜单闭包，不含父目录，
        // 如果目录也要过池子检查，菜单会因为找不到父节点而整棵丢失
        Map<Long, Resource> selected = new LinkedHashMap<>();
        for (Resource menu : visibleMenus) {
            Resource current = menu;
            while (current != null && current.active() && current.isVisible()) {
                selected.putIfAbsent(current.getId(), current);
                Long parentId = current.getParentId();
                if (parentId == null || parentId == 0L) {
                    break;
                }
                current = byId.get(parentId);
            }
        }

        List<Resource> ordered = selected.values().stream()
            .sorted(Comparator.comparingInt(Resource::getSortNo).thenComparing(Resource::getId))
            .toList();
        return ResourceAssembler.buildTree(ordered);
    }

    private boolean isPlatformTenant(LxTenant tenant) {
        if (tenant.platformWide()) {
            return true;
        }
        return tenantGateway.findByCode(tenant.tenantCode())
            .map(Tenant::platform)
            .orElse(false);
    }

    private Set<String> currentAuthorities() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return Set.of();
        }
        return authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toSet());
    }
}
