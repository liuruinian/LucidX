import type { Router } from 'vue-router';
import type { useMenuStore } from '@/stores/menu';
import type { NavNode } from '@/types/navigation';
import { resolveRouteComponent } from './componentRegistry';

type MenuStore = ReturnType<typeof useMenuStore>;
type NavigationLoader = () => Promise<NavNode[]>;

const removersByRouter = new WeakMap<Router, Array<() => void>>();
const pendingByRouter = new WeakMap<Router, Promise<string[]>>();

export function flattenNavigation(nodes: NavNode[]): NavNode[] {
  return nodes.flatMap((node) => [node, ...flattenNavigation(node.children ?? [])]);
}

export function resetDynamicRoutes(router: Router) {
  for (const remove of removersByRouter.get(router) ?? []) remove();
  removersByRouter.set(router, []);
}

export function registerDynamicRoutes(router: Router, navTree: NavNode[]): string[] {
  resetDynamicRoutes(router);

  const names: string[] = [];
  const removers: Array<() => void> = [];
  const menuNodes = flattenNavigation(navTree).filter(
    (node) => node.resourceType === 'MENU' && node.visible !== false && node.routePath,
  );

  for (const node of menuNodes) {
    if (router.hasRoute(node.resourceCode)) continue;

    const path = node.routePath?.startsWith('/') ? node.routePath : `/${node.routePath}`;
    const remove = router.addRoute('BasicLayout', {
      path,
      name: node.resourceCode,
      component: resolveRouteComponent(node.component),
      meta: {
        title: node.resourceName,
        resourceCode: node.resourceCode,
        icon: node.icon,
        perm: node.perms,
      },
    });

    removers.push(remove);
    names.push(node.resourceCode);
  }

  removersByRouter.set(router, removers);
  return names;
}

export async function ensureDynamicRoutes(
  router: Router,
  menuStore: MenuStore,
  loader: NavigationLoader,
): Promise<string[]> {
  if (menuStore.loaded) {
    const names = registerDynamicRoutes(router, menuStore.navTree);
    menuStore.markRegistered(names);
    return names;
  }

  const pending = pendingByRouter.get(router);
  if (pending) return pending;

  const request = loader()
    .then((navTree) => {
      menuStore.set(navTree);
      const names = registerDynamicRoutes(router, navTree);
      menuStore.markRegistered(names);
      return names;
    })
    .finally(() => {
      pendingByRouter.delete(router);
    });

  pendingByRouter.set(router, request);
  return request;
}

export async function refreshDynamicRoutes(
  router: Router,
  menuStore: MenuStore,
  loader: NavigationLoader,
): Promise<string[]> {
  pendingByRouter.delete(router);
  const navTree = await loader();
  menuStore.set(navTree);
  const names = registerDynamicRoutes(router, navTree);
  menuStore.markRegistered(names);
  return names;
}
