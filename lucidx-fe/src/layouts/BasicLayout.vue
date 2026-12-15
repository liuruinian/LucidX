<script setup lang="ts">
import { computed } from 'vue';
import { RouterView, useRoute, useRouter } from 'vue-router';
import SidebarMenu from './components/SidebarMenu.vue';
import { useAppearanceStore } from '@/stores/appearance';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';

const route = useRoute();
const router = useRouter();
const menuStore = useMenuStore();
const appearance = useAppearanceStore();
const authStore = useAuthStore();
const pageTitle = computed(() => String(route.meta.title ?? 'LucidX'));
const themeLabel = computed(() => (appearance.theme === 'light' ? '浅色' : '深色'));
const identity = computed(() =>
  authStore.profile ? `${authStore.profile.tenantCode} / ${authStore.profile.username}` : '未登录',
);

async function logout() {
  try {
    await authStore.logout();
  } catch {
    // 远端登出失败也必须清理本地会话并返回登录页。
  } finally {
    menuStore.clear();
    await router.replace('/login');
  }
}
</script>

<template>
  <div class="basic-layout">
    <aside class="basic-layout__sidebar">
      <div class="basic-layout__brand">
        <span class="basic-layout__brand-mark">L</span>
        <span>LucidX</span>
      </div>
      <div class="basic-layout__navigation">
        <SidebarMenu v-if="menuStore.navTree.length" :items="menuStore.navTree" />
        <p v-else class="basic-layout__empty">暂无可见菜单</p>
      </div>
    </aside>

    <div class="basic-layout__body">
      <header class="basic-layout__topbar">
        <div>
          <p class="basic-layout__crumb">LucidX / {{ pageTitle }}</p>
          <h1 class="basic-layout__title">{{ pageTitle }}</h1>
        </div>
        <div class="basic-layout__actions">
          <span class="basic-layout__identity">{{ identity }}</span>
          <button
            type="button"
            class="basic-layout__theme"
            data-testid="theme-toggle"
            @click="appearance.toggleTheme"
          >
            当前主题：<span data-testid="theme-label">{{ themeLabel }}</span>
          </button>
          <button type="button" class="basic-layout__theme" @click="logout">退出</button>
        </div>
      </header>
      <main class="basic-layout__content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped lang="scss">
.basic-layout {
  display: flex;
  min-height: 100vh;
  background: var(--c-canvas);
  color: var(--c-ink-900);

  &__sidebar {
    position: sticky;
    top: 0;
    display: flex;
    width: var(--c-w-sidebar);
    height: 100vh;
    padding: var(--c-s4) var(--c-s3);
    flex-direction: column;
    background: var(--c-sidebar-bg);
    color: var(--c-sidebar-text);
  }

  &__brand {
    display: flex;
    padding: 0 var(--c-s2) var(--c-s5);
    align-items: center;
    gap: var(--c-s2);
    border-bottom: 1px solid var(--c-sidebar-line);
    color: var(--c-sidebar-text-strong);
    font-size: var(--c-text-xl);
    font-weight: 600;
  }

  &__brand-mark {
    display: grid;
    width: 28px;
    height: 28px;
    place-items: center;
    border-radius: var(--c-r-sm);
    background: var(--c-brand-500);
    color: var(--c-on-brand);
    font-size: var(--c-text-md);
  }

  &__navigation {
    min-height: 0;
    padding-top: var(--c-s4);
    overflow-y: auto;
    flex: 1;
  }

  &__empty {
    padding: var(--c-s4) var(--c-s2);
    color: var(--c-sidebar-text);
    font-size: var(--c-text-sm);
  }

  &__body {
    min-width: 0;
    flex: 1;
  }

  &__topbar {
    position: sticky;
    top: 0;
    z-index: 2;
    display: flex;
    min-height: var(--c-h-topbar);
    padding: var(--c-s3) var(--c-s6);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
    background: var(--c-paper);
  }

  &__crumb {
    margin: 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-xs);
  }

  &__title {
    margin: var(--c-s1) 0 0;
    font-size: var(--c-text-lg);
    line-height: var(--c-lh-tight);
  }

  &__theme {
    min-width: 132px;
    height: var(--c-h-control);
    padding: 0 var(--c-s3);
    border: 1px solid var(--c-line-strong);
    border-radius: var(--c-r-md);
    background: var(--c-paper);
    color: var(--c-ink-700);
    cursor: pointer;

    &:hover {
      background: var(--c-hover);
    }
  }

  &__actions {
    display: flex;
    align-items: center;
    gap: var(--c-s2);
  }

  &__identity {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__content {
    padding: var(--c-s6);
  }
}

@media (max-width: 767px) {
  .basic-layout {
    flex-direction: column;
  }

  .basic-layout__sidebar {
    position: static;
    width: 100%;
    height: auto;
  }

  .basic-layout__navigation {
    max-height: 240px;
  }

  .basic-layout__topbar,
  .basic-layout__content {
    padding: var(--c-s4);
  }
}
</style>
