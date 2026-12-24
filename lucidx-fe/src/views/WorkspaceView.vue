<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { getMenuTree } from '@/api/menu';
import { getRolePage } from '@/api/role';
import { getTenantPage } from '@/api/tenant';
import { getUserPage } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import { useWorkspaceStore } from '@/stores/workspace';
import type { NavNode } from '@/types/navigation';
import type { Resource } from '@/types/system';

const authStore = useAuthStore();
const menuStore = useMenuStore();
const workspace = useWorkspaceStore();
const loading = ref(true);
const loadError = ref(false);
const lastUpdated = ref<Date | null>(null);
const stats = ref<Partial<Record<'tenants' | 'users' | 'roles' | 'resources', number>>>({});
const roleNames = ref<Record<string, string>>({});
const platformScope = computed(
  () => authStore.profile?.tenantCode.toLowerCase() === 'platform' && !authStore.actingTenantCode,
);

const identity = computed(() => ({
  username: authStore.profile?.username ?? '—',
  tenantCode: authStore.profile?.tenantCode ?? '—',
  roles: authStore.profile?.roles ?? [],
  permissions: authStore.profile?.permissions ?? [],
}));

const roleItems = computed(() =>
  identity.value.roles.map((code) => ({
    code,
    name: roleNames.value[code] ?? fallbackRoleName(code),
  })),
);

const quickLinks = computed(() => {
  const leaves: NavNode[] = [];
  const walk = (nodes: NavNode[]) => {
    nodes.forEach((node) => {
      if (node.children?.length) walk(node.children);
      else if (node.routePath) leaves.push(node);
    });
  };
  walk(menuStore.navTree);
  const byCode = new Map(leaves.map((node) => [node.resourceCode, node]));
  const ordered = [
    ...workspace.pinned.map((code) => byCode.get(code)),
    ...workspace.recent.map((code) => byCode.get(code)),
    ...leaves,
  ].filter((node): node is NavNode => !!node);
  return [...new Map(ordered.map((node) => [node.resourceCode, node])).values()].slice(0, 6);
});

const firstPage = { pageNum: 1, pageSize: 1, filters: {} };
const metricCards = computed(() =>
  [
    {
      key: 'tenants' as const,
      label: '租户总数',
      icon: 'building',
      tone: 'teal',
      permission: 'system:tenant:list',
      scope: platformScope.value ? '平台范围' : '当前租户',
      read: async () => Number((await getTenantPage(firstPage)).total),
    },
    {
      key: 'users' as const,
      label: '用户总数',
      icon: 'users',
      tone: 'blue',
      permission: 'system:user:list',
      scope: platformScope.value ? '平台范围' : '当前租户',
      read: async () => Number((await getUserPage(firstPage)).total),
    },
    {
      key: 'roles' as const,
      label: '角色总数',
      icon: 'shield',
      tone: 'green',
      permission: 'system:role:list',
      scope: platformScope.value ? '平台范围' : '当前租户',
      read: async () => {
        const page = await getRolePage({ pageNum: 1, pageSize: 200, filters: {} });
        roleNames.value = Object.fromEntries(
          page.records.map((role) => [role.roleCode, role.roleName]),
        );
        return Number(page.total);
      },
    },
    {
      key: 'resources' as const,
      label: '资源总数',
      icon: 'tree',
      tone: 'amber',
      permission: 'system:menu:list',
      scope: '平台范围',
      read: async () => countResources(await getMenuTree()),
    },
  ].filter((card) => authStore.hasPermission(card.permission)),
);

const updatedLabel = computed(() => {
  if (!lastUpdated.value) return '';
  return `更新于 ${lastUpdated.value.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })}`;
});

function countResources(nodes: Resource[]): number {
  return nodes.reduce((total, node) => total + 1 + countResources(node.children ?? []), 0);
}

function fallbackRoleName(code: string) {
  const known: Record<string, string> = {
    ROLE_ADMIN: '平台管理员',
    ADMIN: '平台管理员',
    TENANT_ADMIN: '租户管理员',
    ROLE_USER: '普通用户',
    USER: '普通用户',
  };
  return known[code] ?? code.replace(/^ROLE_/, '').replace(/_/g, ' ');
}

async function load() {
  loading.value = true;
  loadError.value = false;
  const results = await Promise.allSettled(
    metricCards.value.map(async (card) => ({ key: card.key, value: await card.read() })),
  );
  stats.value = {};
  for (const result of results) {
    if (result.status === 'fulfilled') stats.value[result.value.key] = result.value.value;
    else loadError.value = true;
  }
  lastUpdated.value = new Date();
  loading.value = false;
}

onMounted(load);
</script>

<template>
  <div class="workspace-view">
    <LxPageHeader subtitle="统一查看当前工作空间、账号权限与快捷入口。" title="工作台">
      <template #meta>
        <span v-if="updatedLabel" class="workspace-view__updated">{{ updatedLabel }}</span>
      </template>
      <template #actions>
        <LxButton
          :loading="loading"
          aria-label="刷新工作台数据"
          size="sm"
          variant="secondary"
          @click="load"
        >
          <LxIcon :size="14" name="refresh" />
          <span>刷新</span>
        </LxButton>
      </template>
    </LxPageHeader>

    <div v-if="loadError" class="workspace-alert" role="status">
      <LxIcon :size="16" name="help" />
      <span>部分数据暂时无法加载，已显示可用结果。</span>
      <button type="button" @click="load">重试</button>
    </div>

    <section
      v-if="metricCards.length"
      :aria-busy="loading"
      :aria-label="platformScope ? '平台数据概览' : '当前租户数据概览'"
      class="overview-strip"
    >
      <div
        v-for="item in metricCards"
        :key="item.key"
        :data-tone="item.tone"
        class="overview-strip__item"
      >
        <span class="overview-strip__icon"><LxIcon :name="item.icon" :size="16" /></span>
        <span class="overview-strip__label">
          {{ item.label }}
          <small>{{ item.scope }}</small>
        </span>
        <strong :class="{ 'is-loading': loading }">{{ stats[item.key] ?? '—' }}</strong>
      </div>
    </section>

    <div class="workspace-grid">
      <section class="workspace-panel">
        <div class="workspace-panel__header">
          <div>
            <h2>快捷入口</h2>
            <p>固定常用页面，最近访问会自动排在前面。</p>
          </div>
        </div>
        <div v-if="quickLinks.length" class="quick-links">
          <div v-for="item in quickLinks" :key="item.resourceCode" class="quick-link">
            <RouterLink
              :to="item.routePath || '/404'"
              class="quick-link__main"
              @click="workspace.recordVisit(item.resourceCode)"
            >
              <span class="quick-link__icon"
                ><LxIcon :name="item.icon || 'grid'" :size="18"
              /></span>
              <span class="quick-link__text">
                <strong>{{ item.resourceName }}</strong>
                <small>{{ item.resourceCode }}</small>
              </span>
              <LxIcon :size="15" name="chevronRight" />
            </RouterLink>
            <button
              :aria-label="`${workspace.isPinned(item.resourceCode) ? '取消固定' : '固定'}${item.resourceName}`"
              :aria-pressed="workspace.isPinned(item.resourceCode)"
              class="quick-link__pin"
              type="button"
              @click="workspace.togglePin(item.resourceCode)"
            >
              {{ workspace.isPinned(item.resourceCode) ? '已固定' : '固定' }}
            </button>
          </div>
        </div>
        <div v-else class="workspace-empty">
          <span class="workspace-empty__icon"><LxIcon :size="18" name="grid" /></span>
          <strong>暂无快捷入口</strong>
          <p>当前账号还没有可直接访问的管理菜单。</p>
        </div>
      </section>

      <section class="workspace-panel account-panel">
        <div class="workspace-panel__header">
          <div>
            <h2>当前账号</h2>
            <p>身份与权限来自当前登录会话。</p>
          </div>
        </div>
        <dl class="account-list">
          <div>
            <dt>用户名</dt>
            <dd>{{ identity.username }}</dd>
          </div>
          <div>
            <dt>租户编码</dt>
            <dd class="mono">{{ identity.tenantCode }}</dd>
          </div>
          <div>
            <dt>角色</dt>
            <dd>
              <span v-for="role in roleItems" :key="role.code" class="role-item">
                <strong>{{ role.name }}</strong>
                <small>{{ role.code }}</small>
              </span>
              <span v-if="!roleItems.length">—</span>
            </dd>
          </div>
          <div>
            <dt>权限数量</dt>
            <dd class="num">{{ identity.permissions.length }}</dd>
          </div>
        </dl>
      </section>
    </div>
  </div>
</template>

<style lang="scss" scoped>
.workspace-view {
  display: grid;
  gap: var(--c-s6);

  &__updated {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
  }
}

.workspace-alert {
  display: flex;
  min-height: 40px;
  padding: 0 var(--c-s4);
  align-items: center;
  gap: var(--c-s2);
  border: 1px solid color-mix(in srgb, var(--c-warning-fg) 28%, var(--c-line));
  border-radius: var(--c-r-sm);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
  font-size: var(--c-text-md);

  button {
    margin-left: auto;
    padding: 0;
    border: 0;
    background: transparent;
    color: inherit;
    font-size: inherit;
    font-weight: 600;
    cursor: pointer;
    text-decoration: underline;
    text-underline-offset: 3px;
  }
}

.overview-strip {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 160px), 1fr));
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);

  &__item {
    display: grid;
    min-width: 0;
    padding: var(--c-s4) var(--c-s5);
    grid-template-columns: auto minmax(0, 1fr);
    align-items: center;
    column-gap: var(--c-s2);
    row-gap: 3px;
    border-right: 1px solid var(--c-line);

    &:last-child {
      border-right: 0;
    }

    & > span:not(.overview-strip__icon) {
      color: var(--c-ink-600);
      font-size: var(--c-text-md);
    }

    strong {
      grid-column: 2;
      color: var(--c-ink-900);
      font-size: var(--c-text-3xl);
      line-height: 1.1;
      font-weight: 400;
      font-variant-numeric: tabular-nums;

      &.is-loading {
        color: var(--c-ink-400);
      }
    }

    &[data-tone='teal'] .overview-strip__icon {
      color: var(--c-brand-700);
      background: var(--c-brand-50);
    }

    &[data-tone='blue'] .overview-strip__icon {
      color: var(--c-info-fg);
      background: var(--c-info-bg);
    }

    &[data-tone='green'] .overview-strip__icon {
      color: var(--c-success-fg);
      background: var(--c-success-bg);
    }

    &[data-tone='amber'] .overview-strip__icon {
      color: var(--c-warning-fg);
      background: var(--c-warning-bg);
    }
  }

  &__icon {
    display: grid;
    width: 30px;
    height: 30px;
    grid-row: span 2;
    place-items: center;
    border-radius: var(--c-r-sm);
  }

  &__label {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;

    small {
      display: block;
      margin-top: 2px;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
      font-weight: 400;
    }
  }
}

.workspace-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(320px, 0.75fr);
  gap: var(--c-s6);
}

.workspace-panel {
  min-width: 0;
  padding: var(--c-s6);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);

  &__header {
    display: flex;
    margin-bottom: var(--c-s5);
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);

    h2 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: var(--c-text-xl);
      font-weight: 600;
    }

    p {
      margin: 5px 0 0;
      color: var(--c-ink-600);
      font-size: var(--c-text-md);
    }
  }
}

.quick-links {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s3);
}

.workspace-empty {
  display: grid;
  min-height: 164px;
  padding: var(--c-s6);
  place-items: center;
  align-content: center;
  border: 1px dashed var(--c-line-strong);
  border-radius: var(--c-r-sm);
  text-align: center;

  &__icon {
    display: grid;
    width: 36px;
    height: 36px;
    margin-bottom: var(--c-s3);
    place-items: center;
    border-radius: 50%;
    background: var(--c-sunken);
    color: var(--c-ink-500);
  }

  strong {
    color: var(--c-ink-700);
    font-size: var(--c-text-lg);
    font-weight: 500;
  }

  p {
    margin: var(--c-s1) 0 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-md);
  }
}

.quick-link {
  position: relative;
  display: flex;
  min-width: 0;
  min-height: 68px;
  padding: var(--c-s3) var(--c-s4);
  align-items: center;
  gap: var(--c-s3);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  color: var(--c-ink-700);
  text-decoration: none;
  transition:
    border-color var(--c-dur-fast) var(--c-ease),
    background-color var(--c-dur-fast) var(--c-ease);

  &:hover {
    border-color: var(--c-control-border);
    background: var(--c-hover);
    color: var(--c-ink-900);
  }

  &__main {
    display: flex;
    min-width: 0;
    flex: 1;
    align-items: center;
    gap: var(--c-s3);
    color: inherit;
    text-decoration: none;
  }

  &__pin {
    align-self: flex-start;
    padding: 2px var(--c-s1);
    border: 0;
    border-radius: var(--c-r-xs);
    background: transparent;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    cursor: pointer;

    &:hover,
    &[aria-pressed='true'] {
      background: var(--c-brand-50);
      color: var(--c-brand-700);
    }
  }

  &__icon {
    display: grid;
    width: 34px;
    height: 34px;
    flex: 0 0 34px;
    place-items: center;
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
    color: var(--c-brand-700);
  }

  &__text {
    display: grid;
    min-width: 0;
    flex: 1;
    gap: 3px;

    strong {
      overflow: hidden;
      font-size: var(--c-text-lg);
      font-weight: 500;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    small {
      overflow: hidden;
      color: var(--c-ink-500);
      font-family: var(--c-font-mono);
      font-size: var(--c-text-sm);
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }
}

.account-list {
  display: grid;
  margin: 0;
  gap: 0;

  div {
    display: grid;
    min-height: 44px;
    grid-template-columns: 96px minmax(0, 1fr);
    align-items: center;
    gap: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }

  div:last-child {
    border-bottom: 0;
  }

  dt {
    color: var(--c-ink-600);
    font-size: var(--c-text-md);
  }

  dd {
    overflow: hidden;
    margin: 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-lg);
    text-align: right;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .role-item {
    display: inline-flex;
    margin-left: var(--c-s2);
    flex-direction: column;
    line-height: 1.3;
    text-align: right;

    strong {
      font-size: var(--c-text-md);
      font-weight: 500;
    }

    small {
      color: var(--c-ink-500);
      font-family: var(--c-font-mono);
      font-size: var(--c-text-sm);
    }
  }
}

@media (max-width: 1100px) {
  .workspace-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .overview-strip {
    grid-template-columns: repeat(2, minmax(0, 1fr));

    &__item:nth-child(2) {
      border-right: 0;
    }

    &__item:nth-child(-n + 2) {
      border-bottom: 1px solid var(--c-line);
    }
  }

  .quick-links {
    grid-template-columns: 1fr;
  }
}
</style>
