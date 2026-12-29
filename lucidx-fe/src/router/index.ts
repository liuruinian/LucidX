import { createRouter, createWebHistory } from 'vue-router';
import BasicLayout from '@/layouts/BasicLayout.vue';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import type { NavNode } from '@/types/navigation';
import { ensureDynamicRoutes } from './dynamicRoutes';

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true, title: '登录' },
    },
    {
      path: '/',
      name: 'BasicLayout',
      component: BasicLayout,
      redirect: '/workspace',
      children: [
        {
          path: 'workspace',
          name: 'workspace',
          component: () => import('@/views/WorkspaceView.vue'),
          meta: { title: '工作台' },
        },
        {
          path: 'design',
          name: 'design',
          component: () => import('@/views/DesignSystemView.vue'),
          meta: { title: '设计系统' },
        },
        {
          path: 'ai',
          name: 'ai-dashboard',
          component: () => import('@/views/ai/AiDashboardView.vue'),
          meta: { title: 'AI 工作台', perm: 'ai:supplier:list' },
        },
      ],
    },
    {
      path: '/404',
      name: 'NotFound',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { public: true, title: '页面不存在' },
    },
    {
      path: '/developer',
      name: 'developer',
      component: () => import('@/views/developer/DeveloperPortalView.vue'),
      meta: { public: true, title: 'OpenAPI 开发者门户' },
    },
    {
      path: '/ai/chat/:uuid',
      name: 'ai-public-chat',
      component: () => import('@/views/ai/PublicChatView.vue'),
      meta: { public: true, title: 'AI 对话' },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'RouteNotFound',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { public: true, title: '页面不存在' },
    },
  ],
  scrollBehavior() {
    return { top: 0 };
  },
});

let navigationLoader: () => Promise<NavNode[]> = async () => {
  throw new Error('导航加载器尚未初始化');
};

export function setNavigationLoader(loader: () => Promise<NavNode[]>) {
  navigationLoader = loader;
}

router.beforeEach(async (to) => {
  const authStore = useAuthStore();
  if (to.name === 'login') {
    await authStore.restoreSession();
    return authStore.isAuthenticated ? { path: '/workspace' } : true;
  }
  if (to.meta.public && to.name !== 'RouteNotFound') return true;
  await authStore.restoreSession();
  if (!authStore.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } };
  }

  const menuStore = useMenuStore();
  try {
    await ensureDynamicRoutes(router, menuStore, navigationLoader);
  } catch {
    return { name: 'login' };
  }

  if (to.name === 'RouteNotFound') {
    const resolved = router.resolve(to.fullPath);
    if (resolved.name !== 'RouteNotFound') return resolved.fullPath;
  }

  return true;
});

export default router;
