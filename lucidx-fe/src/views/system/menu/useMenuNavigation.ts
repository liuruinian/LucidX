import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { getNavigation } from '@/api/menu';
import { flattenNavigation, refreshDynamicRoutes } from '@/router/dynamicRoutes';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';

/** 资源树包含全部权限，侧栏和动态路由只使用当前身份的导航接口。 */
export function useMenuNavigation() {
  const router = useRouter();
  const auth = useAuthStore();
  const menuStore = useMenuStore();
  const navigationFailed = ref(false);
  const refreshingNavigation = ref(false);

  async function refreshNavigation() {
    if (refreshingNavigation.value) return;
    refreshingNavigation.value = true;
    const { tenantId, userId } = auth.profile ?? {};
    const actingTenant = auth.actingTenantCode;
    const current = router.currentRoute.value;
    const code = current.meta.resourceCode;
    const previous = flattenNavigation(menuStore.navTree).find(
      (item) => item.resourceCode === code,
    );
    try {
      const names = await refreshDynamicRoutes(router, menuStore, async () => {
        const tree = await getNavigation();
        if (
          !auth.profile ||
          auth.profile.tenantId !== tenantId ||
          auth.profile.userId !== userId ||
          actingTenant !== auth.actingTenantCode
        ) {
          throw new Error('登录身份已变更');
        }
        return tree;
      });
      navigationFailed.value = false;
      // 重新注册路由不会更新已匹配的页面。用户已离开时不打断新的导航。
      if (router.currentRoute.value !== current || typeof code !== 'string') return;
      if (!names.includes(code)) {
        await router.replace({ name: 'workspace' });
        return;
      }
      const next = flattenNavigation(menuStore.navTree).find((item) => item.resourceCode === code);
      if (
        next &&
        (next.resourceName !== current.meta.title ||
          next.routePath !== previous?.routePath ||
          next.component !== previous?.component)
      ) {
        await router.replace({ name: code, query: current.query, hash: current.hash, force: true });
      }
    } catch {
      navigationFailed.value = true;
    } finally {
      refreshingNavigation.value = false;
    }
  }

  return { navigationFailed, refreshingNavigation, refreshNavigation };
}
