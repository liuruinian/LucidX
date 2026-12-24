<script lang="ts" setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { RouterView, useRoute, useRouter } from 'vue-router';
import LxIcon from '@/components/ui/LxIcon.vue';
import SidebarMenu from './components/SidebarMenu.vue';
import { useAppearanceStore } from '@/stores/appearance';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import { useWorkspaceStore } from '@/stores/workspace';

const route = useRoute();
const router = useRouter();
const menuStore = useMenuStore();
const workspace = useWorkspaceStore();
const appearance = useAppearanceStore();
const authStore = useAuthStore();
const mobileOpen = ref(false);
const isMobile = ref(window.matchMedia?.('(max-width: 900px)').matches ?? false);
const sidebar = ref<HTMLElement>();
const content = ref<HTMLElement>();
const mobileClose = ref<HTMLButtonElement>();
const menuButton = ref<HTMLButtonElement>();
const mobileQuery = window.matchMedia?.('(max-width: 900px)');
let previousOverflow = '';
let restoreFocusOnClose = true;
const themeLabel = computed(() => (appearance.theme === 'light' ? '浅色' : '深色'));
const identity = computed(() =>
  authStore.profile ? `${authStore.profile.tenantCode} / ${authStore.profile.username}` : '未登录',
);
const tenantCode = computed(() => authStore.profile?.tenantCode ?? 'workspace');
const username = computed(() => authStore.profile?.username ?? 'user');
const breadcrumb = computed(() => {
  const parts = route.matched
    .map((record) => record.meta.title)
    .filter((title): title is string => typeof title === 'string' && title.length > 0);
  return parts.length ? parts.join(' / ') : 'LucidX';
});

watch(
  () => route.fullPath,
  () => {
    const movedFromMobileNavigation = isMobile.value && mobileOpen.value;
    if (typeof route.meta.resourceCode === 'string') workspace.recordVisit(route.meta.resourceCode);
    closeMobileNavigation(false);
    if (movedFromMobileNavigation) void nextTick(() => content.value?.focus());
  },
);

watch(mobileOpen, async (open) => {
  if (open) {
    previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    await nextTick();
    mobileClose.value?.focus();
    return;
  }

  document.body.style.overflow = previousOverflow;
  if (restoreFocusOnClose) {
    await nextTick();
    menuButton.value?.focus();
  }
  restoreFocusOnClose = true;
});

watch(isMobile, (mobile) => {
  if (!mobile && mobileOpen.value) closeMobileNavigation(false);
});

function onMediaChange(event: MediaQueryListEvent) {
  isMobile.value = event.matches;
}

function openMobileNavigation() {
  if (!isMobile.value || mobileOpen.value) return;
  restoreFocusOnClose = true;
  mobileOpen.value = true;
}

function closeMobileNavigation(restoreFocus = true) {
  if (!mobileOpen.value) return;
  restoreFocusOnClose = restoreFocus;
  mobileOpen.value = false;
}

function onKeydown(event: KeyboardEvent) {
  if (!mobileOpen.value) return;
  if (event.key === 'Escape') {
    event.preventDefault();
    closeMobileNavigation();
    return;
  }
  if (event.key !== 'Tab' || !sidebar.value) return;

  const focusable = [
    ...sidebar.value.querySelectorAll<HTMLElement>(
      'button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])',
    ),
  ].filter(
    (element) => !element.hasAttribute('hidden') && element.getAttribute('aria-hidden') !== 'true',
  );
  if (!focusable.length) {
    event.preventDefault();
    sidebar.value.focus();
    return;
  }

  const first = focusable[0];
  const last = focusable[focusable.length - 1];
  const active = document.activeElement;
  if (event.shiftKey && (active === first || !sidebar.value.contains(active))) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && (active === last || !sidebar.value.contains(active))) {
    event.preventDefault();
    first.focus();
  }
}

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown);
  mobileQuery?.removeEventListener?.('change', onMediaChange);
  if (mobileOpen.value) document.body.style.overflow = previousOverflow;
});
window.addEventListener('keydown', onKeydown);
mobileQuery?.addEventListener?.('change', onMediaChange);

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
    <button
      v-if="mobileOpen"
      aria-label="关闭导航"
      class="basic-layout__scrim"
      type="button"
      @click="closeMobileNavigation()"
    />

    <aside
      :id="isMobile ? 'mobile-navigation' : undefined"
      :aria-hidden="isMobile && !mobileOpen ? 'true' : undefined"
      :aria-label="mobileOpen ? '导航菜单' : undefined"
      :aria-modal="mobileOpen || undefined"
      :data-open="mobileOpen || undefined"
      :role="mobileOpen ? 'dialog' : undefined"
      :tabindex="mobileOpen ? -1 : undefined"
      class="basic-layout__sidebar"
      ref="sidebar"
      :inert="isMobile && !mobileOpen ? true : undefined"
    >
      <div class="basic-layout__brand">
        <span aria-hidden="true" class="basic-layout__brand-mark">
          <svg fill="none" viewBox="0 0 28 28">
            <path d="M14 3.5a10.5 10.5 0 1 0 10.5 10.5H14V3.5Z" fill="currentColor" />
            <path
              d="M17.5 3.8A10.5 10.5 0 0 1 24.2 10.5H17.5V3.8Z"
              fill="currentColor"
              opacity=".58"
            />
          </svg>
        </span>
        <span class="basic-layout__brand-name">LucidX</span>
        <button
          ref="mobileClose"
          aria-label="关闭导航"
          class="basic-layout__mobile-close"
          type="button"
          @click="closeMobileNavigation()"
        >
          <LxIcon :size="18" name="close" />
        </button>
      </div>

      <div class="basic-layout__workspace">
        <span class="basic-layout__workspace-label">当前工作空间</span>
        <div class="basic-layout__workspace-value">
          <LxIcon :size="16" name="building" />
          <span class="basic-layout__workspace-code">{{ tenantCode }}</span>
          <span class="basic-layout__workspace-tag">{{
            tenantCode.toLowerCase() === 'platform' ? '平台租户' : '企业租户'
          }}</span>
        </div>
      </div>

      <div class="basic-layout__navigation">
        <SidebarMenu v-if="menuStore.navTree.length" :items="menuStore.navTree" />
        <p v-else class="basic-layout__empty">暂无可见菜单</p>
      </div>

      <div class="basic-layout__user">
        <span class="basic-layout__avatar">{{ username.slice(0, 1).toUpperCase() }}</span>
        <span class="basic-layout__user-text">
          <strong>{{ username }}</strong>
          <small>{{ tenantCode }}</small>
        </span>
        <button
          aria-label="退出登录"
          class="basic-layout__icon-button"
          title="退出登录"
          type="button"
          @click="logout"
        >
          <LxIcon :size="17" name="logout" />
        </button>
      </div>
    </aside>

    <div :inert="mobileOpen ? true : undefined" class="basic-layout__body">
      <header class="basic-layout__topbar">
        <div class="basic-layout__topbar-left">
          <button
            ref="menuButton"
            :aria-expanded="mobileOpen"
            aria-controls="mobile-navigation"
            aria-label="打开导航"
            class="basic-layout__icon-button basic-layout__menu-button"
            type="button"
            @click="openMobileNavigation"
          >
            <LxIcon :size="19" name="menu" />
          </button>
          <span class="basic-layout__crumb">{{ breadcrumb }}</span>
          <span class="basic-layout__mobile-workspace" :title="tenantCode">{{ tenantCode }}</span>
        </div>
        <div class="basic-layout__actions">
          <span class="basic-layout__identity">{{ identity }}</span>
          <button
            :aria-label="`切换到${themeLabel === '浅色' ? '深色' : '浅色'}主题`"
            :aria-pressed="appearance.theme === 'dark'"
            :title="`切换到${themeLabel === '浅色' ? '深色' : '浅色'}主题`"
            class="basic-layout__theme"
            data-testid="theme-toggle"
            type="button"
            @click="appearance.toggleTheme"
          >
            <LxIcon :name="appearance.theme === 'light' ? 'moon' : 'sun'" :size="16" />
            <span data-testid="theme-label">{{ themeLabel }}</span>
          </button>
          <button
            aria-label="退出登录"
            class="basic-layout__icon-button"
            title="退出登录"
            type="button"
            @click="logout"
          >
            <LxIcon :size="17" name="logout" />
          </button>
        </div>
      </header>

      <main ref="content" class="basic-layout__content" tabindex="-1">
        <div class="basic-layout__sheet">
          <RouterView />
        </div>
      </main>
    </div>
  </div>
</template>

<style lang="scss" scoped>
.basic-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--c-canvas);
  color: var(--c-ink-900);

  &__scrim {
    display: none;
  }

  &__sidebar {
    position: relative;
    z-index: var(--c-z-drawer);
    display: flex;
    width: var(--c-w-sidebar);
    height: 100vh;
    padding: var(--c-s5) var(--c-s3) var(--c-s3);
    flex: 0 0 var(--c-w-sidebar);
    flex-direction: column;
    background: var(--c-sidebar-bg);
    color: var(--c-sidebar-text);
  }

  &__brand {
    display: flex;
    min-height: 36px;
    padding: 0 var(--c-s2);
    align-items: center;
    gap: 10px;
    color: var(--c-sidebar-text-strong);
  }

  &__brand-mark {
    display: grid;
    width: 28px;
    height: 28px;
    place-items: center;
    border-radius: 8px;
    background: var(--c-brand-600);
    color: var(--c-on-brand);
  }

  &__brand-mark svg {
    width: 22px;
    height: 22px;
  }

  &__brand-name {
    font-size: 19px;
    font-weight: 600;
    letter-spacing: -0.035em;
  }

  &__mobile-close {
    display: none;
    width: 32px;
    height: 32px;
    margin-left: auto;
    padding: 0;
    place-items: center;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-sidebar-text);
    cursor: pointer;
  }

  &__workspace {
    display: grid;
    margin: var(--c-s5) var(--c-s1) var(--c-s4);
    padding: var(--c-s3);
    gap: 6px;
    border: 1px solid var(--c-sidebar-line);
    border-radius: var(--c-r-md);
    background: color-mix(in srgb, var(--c-paper) 54%, transparent);
  }

  &__workspace-label {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__workspace-value {
    display: flex;
    min-width: 0;
    align-items: center;
    gap: var(--c-s2);
    color: var(--c-sidebar-text-strong);
    font-size: var(--c-text-lg);
    font-weight: 500;
  }

  &__workspace-code {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__workspace-tag {
    margin-left: auto;
    padding: 2px 6px;
    border-radius: 4px;
    background: var(--c-brand-50);
    color: var(--c-brand-700);
    font-size: 10px;
    font-weight: 500;
    letter-spacing: 0.02em;
  }

  &__navigation {
    min-height: 0;
    overflow-y: auto;
    flex: 1;
    overscroll-behavior: contain;
  }

  &__empty {
    margin: 0;
    padding: var(--c-s4) var(--c-s2);
    color: var(--c-sidebar-text);
    font-size: var(--c-text-md);
  }

  &__user {
    display: flex;
    margin-top: var(--c-s3);
    padding: var(--c-s3) var(--c-s2) 0;
    align-items: center;
    gap: 10px;
    border-top: 1px solid var(--c-sidebar-line);
  }

  &__avatar {
    display: grid;
    width: 32px;
    height: 32px;
    flex: 0 0 32px;
    place-items: center;
    border-radius: 50%;
    background: var(--c-brand-50);
    color: var(--c-brand-700);
    font-size: var(--c-text-md);
    font-weight: 600;
  }

  &__user-text {
    display: grid;
    min-width: 0;
    flex: 1;
    line-height: 1.25;

    strong {
      overflow: hidden;
      color: var(--c-sidebar-text-strong);
      font-size: var(--c-text-md);
      font-weight: 500;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    small {
      overflow: hidden;
      margin-top: 3px;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }

  &__icon-button {
    display: grid;
    width: 32px;
    height: 32px;
    padding: 0;
    place-items: center;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-500);
    cursor: pointer;
    transition:
      background-color var(--c-dur-fast) var(--c-ease),
      color var(--c-dur-fast) var(--c-ease);

    &:hover {
      background: var(--c-hover);
      color: var(--c-ink-900);
    }
  }

  &__body {
    min-width: 0;
    flex: 1;
  }

  &__topbar {
    display: flex;
    height: var(--c-h-topbar);
    padding: 0 var(--c-s5);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    background: var(--c-topbar-bg);
  }

  &__topbar-left,
  &__actions {
    display: flex;
    min-width: 0;
    align-items: center;
    gap: var(--c-s2);
  }

  &__menu-button {
    display: none;
  }

  &__crumb {
    overflow: hidden;
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__mobile-workspace {
    display: none;
    min-width: 0;
    max-width: 120px;
    overflow: hidden;
    padding: 2px var(--c-s2);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-pill);
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &__identity {
    margin-right: var(--c-s1);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__theme {
    display: inline-flex;
    height: 32px;
    padding: 0 10px;
    align-items: center;
    gap: 7px;
    border: 1px solid var(--c-line-strong);
    border-radius: var(--c-r-sm);
    background: color-mix(in srgb, var(--c-paper) 70%, transparent);
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    cursor: pointer;
    transition:
      background-color var(--c-dur-fast) var(--c-ease),
      border-color var(--c-dur-fast) var(--c-ease);

    &:hover {
      border-color: var(--c-control-border);
      background: var(--c-paper);
      color: var(--c-ink-900);
    }
  }

  &__content {
    outline: none;
    height: calc(100vh - var(--c-h-topbar));
    padding: 0 var(--c-sheet-inset) var(--c-sheet-inset) 0;
    overflow: auto;
    overscroll-behavior: contain;
  }

  &__sheet {
    min-height: 100%;
    padding: var(--c-content-pad);
    border: 1px solid var(--c-sheet-border);
    border-radius: 0 var(--c-sheet-radius) var(--c-sheet-radius) 0;
    background: var(--c-paper);
  }
}

@media (max-width: 900px) {
  .basic-layout {
    &__scrim {
      position: fixed;
      inset: 0;
      z-index: calc(var(--c-z-drawer) - 1);
      display: block;
      border: 0;
      background: var(--c-scrim);
    }

    &__sidebar {
      position: fixed;
      top: 0;
      bottom: 0;
      left: 0;
      width: min(292px, calc(100vw - 48px));
      height: 100dvh;
      flex-basis: auto;
      box-shadow: var(--c-e3);
      transform: translateX(-102%);
      transition: transform var(--c-dur-base) var(--c-ease);

      &[data-open] {
        transform: translateX(0);
      }
    }

    &__mobile-close,
    &__menu-button {
      display: grid;
    }

    &__topbar {
      padding: 0 var(--c-s3);
    }

    &__identity {
      display: none;
    }

    &__mobile-workspace {
      display: inline-block;
    }

    &__content {
      height: calc(100dvh - var(--c-h-topbar));
      padding: 0;
    }

    &__sheet {
      min-height: calc(100dvh - var(--c-h-topbar));
      padding: var(--c-s4);
      border-right: 0;
      border-bottom: 0;
      border-left: 0;
      border-radius: 0;
    }
  }
}

@media (max-width: 520px) {
  .basic-layout {
    &__theme span {
      display: none;
    }

    &__theme {
      width: 32px;
      padding: 0;
      justify-content: center;
    }

    &__sheet {
      padding: var(--c-s4) var(--c-s3);
    }
  }
}
</style>
