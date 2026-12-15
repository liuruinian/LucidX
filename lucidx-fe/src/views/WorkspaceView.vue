<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { RouterLink } from 'vue-router';
import { getResourceTree } from '@/api/resource';
import { getRolePage } from '@/api/role';
import { getTenantPage } from '@/api/tenant';
import { getUserPage } from '@/api/user';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import type { NavNode } from '@/types/navigation';
import type { Resource } from '@/types/system';

const authStore = useAuthStore();
const menuStore = useMenuStore();
const loading = ref(true);
const stats = ref<{
  tenants: number | null;
  users: number | null;
  roles: number | null;
  resources: number | null;
}>({
  tenants: null,
  users: null,
  roles: null,
  resources: null,
});

const identity = computed(() => ({
  username: authStore.profile?.username ?? '—',
  tenantCode: authStore.profile?.tenantCode ?? '—',
  roles: authStore.profile?.roles ?? [],
  permissions: authStore.profile?.permissions ?? [],
}));

const quickLinks = computed(() => {
  const leaves: NavNode[] = [];
  const walk = (nodes: NavNode[]) => {
    nodes.forEach((node) => {
      if (node.children?.length) walk(node.children);
      else if (node.routePath) leaves.push(node);
    });
  };
  walk(menuStore.navTree);
  return leaves.slice(0, 6);
});

function countResources(nodes: Resource[]): number {
  return nodes.reduce((total, node) => total + 1 + countResources(node.children ?? []), 0);
}

async function load() {
  loading.value = true;
  const [tenants, users, roles, resources] = await Promise.allSettled([
    getTenantPage({ pageNum: 1, pageSize: 1, filters: {} }),
    getUserPage({ pageNum: 1, pageSize: 1, filters: {} }),
    getRolePage({ pageNum: 1, pageSize: 1, filters: {} }),
    getResourceTree(),
  ]);
  stats.value = {
    tenants: tenants.status === 'fulfilled' ? Number(tenants.value.total) : null,
    users: users.status === 'fulfilled' ? Number(users.value.total) : null,
    roles: roles.status === 'fulfilled' ? Number(roles.value.total) : null,
    resources: resources.status === 'fulfilled' ? countResources(resources.value) : null,
  };
  loading.value = false;
}

onMounted(load);
</script>

<template>
  <div class="workspace-view">
    <LxPageHeader title="工作台" subtitle="统一查看当前工作空间、账号权限与常用管理入口。" />

    <section class="overview-strip" aria-label="平台数据概览">
      <div
        v-for="item in [
          { label: '租户总数', value: stats.tenants },
          { label: '用户总数', value: stats.users },
          { label: '角色总数', value: stats.roles },
          { label: '资源总数', value: stats.resources },
        ]"
        :key="item.label"
        class="overview-strip__item"
      >
        <span>{{ item.label }}</span>
        <strong :class="{ 'is-loading': loading }">{{ item.value ?? '—' }}</strong>
      </div>
    </section>

    <div class="workspace-grid">
      <section class="workspace-panel">
        <div class="workspace-panel__header">
          <div>
            <h2>常用管理</h2>
            <p>从当前账号可见的菜单快速进入。</p>
          </div>
        </div>
        <div class="quick-links">
          <RouterLink
            v-for="item in quickLinks"
            :key="item.resourceCode"
            :to="item.routePath || '/404'"
            class="quick-link"
          >
            <span class="quick-link__icon"><LxIcon :name="item.icon || 'grid'" :size="18" /></span>
            <span class="quick-link__text">
              <strong>{{ item.resourceName }}</strong>
              <small>{{ item.resourceCode }}</small>
            </span>
            <LxIcon name="chevronRight" :size="15" />
          </RouterLink>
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
            <dd>{{ identity.roles.join('、') || '—' }}</dd>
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

<style scoped lang="scss">
.workspace-view {
  display: grid;
  gap: var(--c-s6);
}

.overview-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);

  &__item {
    display: grid;
    padding: var(--c-s5) var(--c-s6);
    gap: var(--c-s2);
    border-right: 1px solid var(--c-line);

    &:last-child {
      border-right: 0;
    }

    span {
      color: var(--c-ink-600);
      font-size: var(--c-text-md);
    }

    strong {
      color: var(--c-ink-900);
      font-size: var(--c-text-3xl);
      line-height: 1.1;
      font-weight: 400;
      font-variant-numeric: tabular-nums;

      &.is-loading {
        color: var(--c-ink-400);
      }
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

.quick-link {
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
