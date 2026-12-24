<script lang="ts" setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  bindApiKey,
  changeApiKeyStatus,
  createApiKey,
  createOpenApiRoute,
  deleteApiKey,
  deleteOpenApiRoute,
  getApiKeyAuthorization,
  getApiKeyCredential,
  getApiKeyPage,
  getBindableUsers,
  getOpenApiRoutePage,
  rotateApiKeySecret,
  saveApiKeyAuthorization,
  syncApiKey,
  syncOpenApiRoutes,
  unbindApiKey,
  updateApiKey,
  updateOpenApiRoute,
} from '@/api/apikey';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxPagination from '@/components/data/LxPagination.vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import { useAuthStore } from '@/stores/auth';
import type {
  ApiKeyCreateInput,
  ApiKeyCredential,
  ApiKeyItem,
  ApiKeySecretResult,
  ApiKeyUpdateInput,
  BindUserOption,
  OpenApiRoute,
  OpenApiRouteCreateInput,
  OpenApiRouteSyncResult,
  OpenApiRouteUpdateInput,
} from '@/types/apikey';
import ApiKeyAuthorizeDialog from './components/ApiKeyAuthorizeDialog.vue';
import ApiKeyDebugDialog from './components/ApiKeyDebugDialog.vue';
import ApiKeyFormDialog from './components/ApiKeyFormDialog.vue';
import OpenApiRouteFormDialog from './components/OpenApiRouteFormDialog.vue';

defineOptions({ name: 'ApiKeyView' });

const authStore = useAuthStore();
const route = useRoute();
const router = useRouter();
const activeTab = ref<'keys' | 'routes'>(route.query.tab === 'routes' ? 'routes' : 'keys');
const routesLoaded = ref(false);

const keyKeyword = ref('');
const keyStatus = ref('');
const keyBindStatus = ref('');
const routeKeyword = ref('');
const routeStatus = ref('');
const openMenuId = ref<string | null>(null);
const menuStyle = ref<Record<string, string>>({});

function numberOrEmpty(value: unknown): number | '' {
  if (value === '' || value === null || value === undefined) return '';
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : '';
}

const table = useTable<ApiKeyItem>({
  urlKey: 'apikey_keys',
  filters: { keyword: '', status: '', bindStatus: '' },
  fetchData: (query) =>
    getApiKeyPage({
      ...query,
      keyword: String(query.filters.keyword ?? ''),
      status: numberOrEmpty(query.filters.status),
      bindStatus: numberOrEmpty(query.filters.bindStatus),
    }),
});

const routeTable = useTable<OpenApiRoute>({
  urlKey: 'apikey_routes',
  filters: { keyword: '', status: '' },
  fetchData: (query) =>
    getOpenApiRoutePage({
      ...query,
      keyword: String(query.filters.keyword ?? ''),
      status: String(query.filters.status ?? ''),
    }),
});

keyKeyword.value = String(table.filters.value.keyword ?? '');
keyStatus.value = String(table.filters.value.status ?? '');
keyBindStatus.value = String(table.filters.value.bindStatus ?? '');
routeKeyword.value = String(routeTable.filters.value.keyword ?? '');
routeStatus.value = String(routeTable.filters.value.status ?? '');
const hasKeyFilters = computed(() =>
  Object.values(table.filters.value).some((value) => String(value ?? '').trim().length > 0),
);
const hasRouteFilters = computed(() =>
  Object.values(routeTable.filters.value).some((value) => String(value ?? '').trim().length > 0),
);

watch(table.filters, (current) => {
  keyKeyword.value = String(current.keyword ?? '');
  keyStatus.value = String(current.status ?? '');
  keyBindStatus.value = String(current.bindStatus ?? '');
});
watch(routeTable.filters, (current) => {
  routeKeyword.value = String(current.keyword ?? '');
  routeStatus.value = String(current.status ?? '');
});

watch(
  () => route.query.tab,
  (tab) => {
    const next = tab === 'routes' ? 'routes' : 'keys';
    if (next === activeTab.value) return;
    activeTab.value = next;
    if (next === 'routes' && !routesLoaded.value) void loadRoutes();
  },
);

const keyColumns: LxColumn<ApiKeyItem>[] = [
  {
    id: 'customer',
    header: '客户',
    width: 'long',
    slot: 'customer',
    sortable: true,
    sortField: 'customer_name',
  },
  {
    id: 'appKey',
    header: 'AppKey',
    key: 'appKey',
    width: 'long',
    mono: true,
    slot: 'appKey',
    sortable: true,
    sortField: 'app_key',
  },
  {
    id: 'status',
    header: '状态',
    width: 'short',
    slot: 'status',
    sortable: true,
    sortField: 'status',
  },
  { id: 'bind', header: '绑定用户', width: 'medium', slot: 'bind' },
  { id: 'tenant', header: '租户', width: 'short', slot: 'tenant' },
  { id: 'contact', header: '联系人', width: 'short', slot: 'contact' },
  {
    id: 'updatedAt',
    header: '更新时间',
    width: 'medium',
    value: (row) => formatTime(row.updatedAt),
    sortable: true,
    sortField: 'updated_at',
  },
  { id: 'actions', header: '操作', width: 'auto', slot: 'actions' },
];

const routeColumns: LxColumn<OpenApiRoute>[] = [
  {
    id: 'routeKey',
    header: '路由标识',
    key: 'routeKey',
    width: 120,
    mono: true,
    sortable: true,
    sortField: 'route_key',
  },
  {
    id: 'routeName',
    header: '名称',
    key: 'routeName',
    width: 120,
    sortable: true,
    sortField: 'route_name',
  },
  { id: 'module', header: '模块', key: 'module', width: 80, sortable: true, sortField: 'module' },
  {
    id: 'method',
    header: '方法',
    key: 'httpMethod',
    width: 64,
    mono: true,
    sortable: true,
    sortField: 'http_method',
  },
  {
    id: 'uri',
    header: '路径',
    key: 'uri',
    width: 170,
    mono: true,
    sortable: true,
    sortField: 'uri',
  },
  { id: 'upstream', header: '上游', width: 120, value: (row) => upstreamText(row) },
  { id: 'acl', header: 'ACL', width: 72, slot: 'acl' },
  {
    id: 'status',
    header: '状态',
    width: 72,
    slot: 'routeStatus',
    sortable: true,
    sortField: 'status',
  },
  {
    id: 'sync',
    header: '同步',
    width: 80,
    slot: 'routeSync',
    sortable: true,
    sortField: 'sync_status',
  },
  { id: 'actions', header: '操作', width: 'auto', slot: 'routeActions' },
];

const formOpen = ref(false);
const formMode = ref<'create' | 'edit'>('create');
const editingItem = ref<ApiKeyItem | null>(null);
const formSaving = ref(false);
const formError = ref('');

const secretOpen = ref(false);
const secretResult = ref<ApiKeySecretResult | null>(null);

const credentialOpen = ref(false);
const credentialLoading = ref(false);
const credential = ref<ApiKeyCredential | null>(null);

const bindOpen = ref(false);
const bindTarget = ref<ApiKeyItem | null>(null);
const bindUsers = ref<BindUserOption[]>([]);
const bindUserId = ref('');
const bindLoading = ref(false);
const bindSaving = ref(false);
const bindUserOptions = computed(() =>
  bindUsers.value.map((user) => ({
    value: user.id,
    label: user.nickname ? `${user.nickname}（${user.username}）` : user.username,
  })),
);

const authorizeOpen = ref(false);
const authorizeTarget = ref<ApiKeyItem | null>(null);
const authorizeRoutes = ref<OpenApiRoute[]>([]);
const authorizeIds = ref<string[]>([]);
const authorizeLoading = ref(false);
const authorizeSaving = ref(false);

const routeFormOpen = ref(false);
const routeFormMode = ref<'create' | 'edit'>('create');
const editingRoute = ref<OpenApiRoute | null>(null);
const routeSaving = ref(false);
const routeError = ref('');

const routeSyncOpen = ref(false);
const routeSyncConfirm = ref(false);
const routeSyncCleanup = ref(false);
const routeSyncSaving = ref(false);
const routeSyncResult = ref<OpenApiRouteSyncResult | null>(null);

const debugOpen = ref(false);
const debugTarget = ref<ApiKeyItem | null>(null);

const confirmOpen = ref(false);
const confirmTitle = ref('');
const confirmDescription = ref('');
const confirmAction = ref<(() => Promise<void>) | null>(null);
const confirming = ref(false);

const canDebug = computed(() => authStore.hasPermission('system:apikey:debug'));

function formatTime(value?: string) {
  return value ? value.replace('T', ' ').slice(0, 19) : '—';
}

function upstreamText(route: OpenApiRoute) {
  return route.upstreamNodes.map((node) => `${node.host}:${node.port}`).join(', ') || '—';
}

function syncTagStatus(value: string) {
  if (value === 'SYNCED') return 'ACTIVE';
  if (value === 'FAILED') return 'ERROR';
  return 'PENDING';
}

function syncLabel(value: string) {
  return { SYNCED: '已同步', FAILED: '同步失败', PENDING: '待同步' }[value] ?? value;
}

function bindText(item: ApiKeyItem) {
  if (item.bindStatus !== 1 || !item.userId) return '未绑定';
  if (item.bindNickname && item.bindUsername) return `${item.bindNickname}（${item.bindUsername}）`;
  return item.bindUsername || `用户 ${item.userId}`;
}

async function loadKeys() {
  try {
    await table.load();
  } catch (error) {
    table.rows.value = [];
    table.total.value = 0;
    toast(error instanceof Error ? error.message : 'API-Key 列表加载失败', { type: 'error' });
  }
}

async function loadRoutes() {
  try {
    await routeTable.load();
    routesLoaded.value = true;
  } catch (error) {
    routeTable.rows.value = [];
    routeTable.total.value = 0;
    toast(error instanceof Error ? error.message : 'API 路由加载失败', { type: 'error' });
  }
}

function switchTab(tab: 'keys' | 'routes') {
  activeTab.value = tab;
  void router.replace({
    path: route.path,
    query: { ...route.query, tab },
    hash: route.hash,
  });
  if (tab === 'routes' && !routesLoaded.value) void loadRoutes();
}

function applyKeyFilters() {
  table
    .applyFilters({
      keyword: keyKeyword.value.trim(),
      status: keyStatus.value,
      bindStatus: keyBindStatus.value,
    })
    .catch((error) => {
      table.rows.value = [];
      table.total.value = 0;
      toast(error instanceof Error ? error.message : '查询失败', { type: 'error' });
    });
}

function resetKeyFilters() {
  keyKeyword.value = '';
  keyStatus.value = '';
  keyBindStatus.value = '';
  applyKeyFilters();
}

function applyRouteFilters() {
  routeTable
    .applyFilters({ keyword: routeKeyword.value.trim(), status: routeStatus.value })
    .catch((error) => {
      routeTable.rows.value = [];
      routeTable.total.value = 0;
      toast(error instanceof Error ? error.message : '查询失败', { type: 'error' });
    });
}

function resetRouteFilters() {
  routeKeyword.value = '';
  routeStatus.value = '';
  applyRouteFilters();
}

function openCreateKey() {
  formMode.value = 'create';
  editingItem.value = null;
  formError.value = '';
  formOpen.value = true;
}

function openEditKey(item: ApiKeyItem) {
  formMode.value = 'edit';
  editingItem.value = item;
  formError.value = '';
  formOpen.value = true;
  openMenuId.value = null;
}

async function submitKeyForm(payload: ApiKeyCreateInput | ApiKeyUpdateInput) {
  formError.value = '';
  formSaving.value = true;
  try {
    if ('id' in payload) {
      await updateApiKey({
        ...payload,
        expectedVersion: editingItem.value?.version,
      });
      toast('API Key 已更新', { type: 'success' });
    } else {
      const result = await createApiKey(payload);
      secretResult.value = result;
      secretOpen.value = true;
      toast('API Key 已创建并同步到 APISIX', { type: 'success' });
    }
    formOpen.value = false;
    await loadKeys();
  } catch (error) {
    formError.value = error instanceof Error ? error.message : '保存失败，请稍后重试';
  } finally {
    formSaving.value = false;
  }
}

async function copyText(value: string, label: string) {
  try {
    await navigator.clipboard.writeText(value);
    toast(`${label}已复制`, { type: 'success' });
  } catch {
    toast('复制失败，请手动选择复制', { type: 'error' });
  }
}

async function openCredential(item: ApiKeyItem) {
  openMenuId.value = null;
  credential.value = null;
  credentialOpen.value = true;
  credentialLoading.value = true;
  try {
    credential.value = await getApiKeyCredential(item.id);
  } catch (error) {
    toast(error instanceof Error ? error.message : '凭证加载失败', { type: 'error' });
    credentialOpen.value = false;
  } finally {
    credentialLoading.value = false;
  }
}

async function openBind(item: ApiKeyItem) {
  openMenuId.value = null;
  bindTarget.value = item;
  bindUserId.value = item.userId ?? '';
  bindUsers.value = [];
  bindOpen.value = true;
  bindLoading.value = true;
  try {
    bindUsers.value = await getBindableUsers();
  } catch (error) {
    toast(error instanceof Error ? error.message : '用户列表加载失败', { type: 'error' });
  } finally {
    bindLoading.value = false;
  }
}

async function saveBind() {
  if (!bindTarget.value || !bindUserId.value) {
    toast('请选择要绑定的用户', { type: 'error' });
    return;
  }
  bindSaving.value = true;
  try {
    await bindApiKey(bindTarget.value.id, bindUserId.value, bindTarget.value.version);
    toast('用户绑定成功，消费者标签已同步', { type: 'success' });
    bindOpen.value = false;
    await loadKeys();
  } catch (error) {
    toast(error instanceof Error ? error.message : '绑定失败', { type: 'error' });
  } finally {
    bindSaving.value = false;
  }
}

function askConfirm(title: string, description: string, action: () => Promise<void>) {
  confirmTitle.value = title;
  confirmDescription.value = description;
  confirmAction.value = action;
  confirmOpen.value = true;
}

function unbind(item: ApiKeyItem) {
  openMenuId.value = null;
  askConfirm(
    '解绑用户',
    `确认解除“${item.customerName}”与当前用户的绑定？解绑后该 AppKey 将无法调用任何接口。`,
    async () => {
      await unbindApiKey(item.id, item.version);
      toast('已解绑，消费者标签已收紧为 __none__', { type: 'success' });
      await loadKeys();
    },
  );
}

function toggleStatus(item: ApiKeyItem) {
  openMenuId.value = null;
  const next = item.status === 1 ? 0 : 1;
  const actionText = next === 1 ? '启用' : '禁用';
  askConfirm(
    `${actionText} API Key`,
    `确认${actionText}“${item.customerName}”的 API Key？${next === 0 ? '禁用后该 AppKey 将立即无法访问。' : '启用后仍需已绑定且已授权才能访问。'}`,
    async () => {
      await changeApiKeyStatus(item.id, next, item.version);
      toast(`API Key 已${actionText}`, { type: 'success' });
      await loadKeys();
    },
  );
}

async function openAuthorize(item: ApiKeyItem) {
  openMenuId.value = null;
  authorizeTarget.value = item;
  authorizeRoutes.value = [];
  authorizeIds.value = [];
  authorizeOpen.value = true;
  authorizeLoading.value = true;
  try {
    const data = await getApiKeyAuthorization(item.id);
    authorizeRoutes.value = data.routes;
    authorizeIds.value = data.authorizedRouteIds;
  } catch (error) {
    toast(error instanceof Error ? error.message : '授权数据加载失败', { type: 'error' });
    authorizeOpen.value = false;
  } finally {
    authorizeLoading.value = false;
  }
}

async function saveAuthorize(ids: string[]) {
  if (!authorizeTarget.value) return;
  authorizeSaving.value = true;
  try {
    const result = await saveApiKeyAuthorization(
      authorizeTarget.value.id,
      ids,
      authorizeTarget.value.version,
    );
    toast(`API 授权已保存，当前生效 ${result.effectiveRoutes.length} 条路由`, { type: 'success' });
    authorizeOpen.value = false;
    await loadKeys();
  } catch (error) {
    toast(error instanceof Error ? error.message : '保存授权失败', { type: 'error' });
  } finally {
    authorizeSaving.value = false;
  }
}

function rotateSecret(item: ApiKeyItem) {
  openMenuId.value = null;
  askConfirm(
    '更新副本',
    `将为 ${item.appKey} 生成新的 Secret 并覆盖 APISIX HMAC 凭证，旧 Secret 会立即失效。请确认已通知调用方。`,
    async () => {
      const result = await rotateApiKeySecret(item.id, item.version);
      secretResult.value = result;
      secretOpen.value = true;
      toast('Secret 已轮换，旧 Secret 已失效', { type: 'success' });
      await loadKeys();
    },
  );
}

async function syncKey(item: ApiKeyItem) {
  openMenuId.value = null;
  try {
    const result = await syncApiKey(item.id);
    toast(`重新同步成功，当前生效 ${result.effectiveRoutes.length} 条路由`, { type: 'success' });
  } catch (error) {
    toast(error instanceof Error ? error.message : '重新同步失败', { type: 'error' });
  }
  await loadKeys();
}

function removeKey(item: ApiKeyItem) {
  openMenuId.value = null;
  askConfirm(
    '删除 API Key',
    `将同步删除 APISIX Consumer / HMAC 凭证，并删除“${item.customerName}”的 API Key 记录。操作不可恢复。`,
    async () => {
      await deleteApiKey(item.id, item.version);
      toast('API Key 已删除并清理 APISIX 凭证', { type: 'success' });
      await loadKeys();
    },
  );
}

function openDebug(item: ApiKeyItem) {
  openMenuId.value = null;
  debugTarget.value = item;
  debugOpen.value = true;
}

async function runConfirm() {
  if (!confirmAction.value) return;
  confirming.value = true;
  try {
    await confirmAction.value();
    confirmOpen.value = false;
  } catch (error) {
    toast(error instanceof Error ? error.message : '操作失败', { type: 'error' });
  } finally {
    confirming.value = false;
  }
}

function openCreateRoute() {
  routeFormMode.value = 'create';
  editingRoute.value = null;
  routeError.value = '';
  routeFormOpen.value = true;
}

function openEditRoute(route: OpenApiRoute) {
  routeFormMode.value = 'edit';
  editingRoute.value = route;
  routeError.value = '';
  routeFormOpen.value = true;
}

async function submitRouteForm(payload: OpenApiRouteCreateInput | OpenApiRouteUpdateInput) {
  routeError.value = '';
  routeSaving.value = true;
  try {
    if ('id' in payload) {
      await updateOpenApiRoute({
        ...payload,
        expectedVersion: editingRoute.value?.version,
      });
      toast('API 路由已更新，请重新同步生效', { type: 'success' });
    } else {
      await createOpenApiRoute(payload);
      toast('API 路由已创建，请点击“同步 API 路由”生效', { type: 'success' });
    }
    routeFormOpen.value = false;
    await loadRoutes();
  } catch (error) {
    routeError.value = error instanceof Error ? error.message : '保存路由失败';
  } finally {
    routeSaving.value = false;
  }
}

function removeRoute(route: OpenApiRoute) {
  askConfirm(
    '删除 API 路由',
    `将立即停用 APISIX 路由“${route.routeKey}”，并删除本地配置。同步时勾选“清理已下线路由”可彻底删除网关侧配置。`,
    async () => {
      await deleteOpenApiRoute(route.id, route.version);
      toast('API 路由已删除，APISIX 路由已停用', { type: 'success' });
      await loadRoutes();
      await loadKeys();
    },
  );
}

function openRouteSync() {
  routeSyncConfirm.value = false;
  routeSyncCleanup.value = false;
  routeSyncResult.value = null;
  routeSyncOpen.value = true;
}

async function runRouteSync() {
  if (!routeSyncConfirm.value) {
    toast('请先勾选确认：已知晓未授权 AppKey 将被拒绝', { type: 'error' });
    return;
  }
  routeSyncSaving.value = true;
  routeSyncResult.value = null;
  try {
    const result = await syncOpenApiRoutes(true, routeSyncCleanup.value);
    routeSyncResult.value = result;
    toast(
      `同步完成：新建 ${result.createdCount}，更新 ${result.updatedCount}，停用 ${result.disabledCount}，清理 ${result.deletedCount}，失败 ${result.failedCount}`,
      { type: result.failedCount ? 'error' : 'success' },
    );
    await loadRoutes();
    await loadKeys();
  } catch (error) {
    toast(error instanceof Error ? error.message : '同步 API 路由失败', { type: 'error' });
  } finally {
    routeSyncSaving.value = false;
  }
}

function toggleMenu(id: string, event: MouseEvent) {
  if (openMenuId.value === id) {
    closeMenu();
    return;
  }
  const trigger = event.currentTarget as HTMLElement | null;
  const bounds = trigger?.getBoundingClientRect();
  if (!bounds) return;
  const right = Math.max(12, window.innerWidth - bounds.right);
  const below = bounds.bottom + 4;
  menuStyle.value = { top: `${below}px`, right: `${right}px` };
  openMenuId.value = id;
  void nextTick(() => {
    const menu = document.querySelector<HTMLElement>('.ak-menu');
    if (!menu) return;
    const menuBounds = menu.getBoundingClientRect();
    const top =
      menuBounds.bottom > window.innerHeight - 12
        ? Math.max(12, bounds.top - menuBounds.height - 4)
        : below;
    menuStyle.value = { top: `${top}px`, right: `${right}px` };
  });
}

function closeMenu() {
  openMenuId.value = null;
  menuStyle.value = {};
}

onMounted(() => {
  document.addEventListener('click', closeMenu);
  window.addEventListener('scroll', closeMenu, true);
  window.addEventListener('resize', closeMenu);
  if (activeTab.value === 'routes') void loadRoutes();
  else void loadKeys();
});

onBeforeUnmount(() => {
  document.removeEventListener('click', closeMenu);
  window.removeEventListener('scroll', closeMenu, true);
  window.removeEventListener('resize', closeMenu);
});
</script>

<template>
  <div class="ak-page">
    <LxPageHeader
      subtitle="管理客户 API-Key、绑定同租户用户、API 授权，并同步 APISIX Consumer 与 HMAC 凭证。"
      title="API Key"
    >
      <template #actions>
        <LxButton variant="secondary" @click="activeTab === 'keys' ? loadKeys() : loadRoutes()">
          <LxIcon :size="15" name="refresh" />
          刷新
        </LxButton>
        <template v-if="activeTab === 'keys'">
          <LxButton v-perm="'system:apikey:create'" variant="primary" @click="openCreateKey"
            >新建 API Key
          </LxButton>
        </template>
        <template v-else>
          <LxButton v-perm="'system:apikey:create'" variant="secondary" @click="openCreateRoute"
            >新建 API 路由
          </LxButton>
          <LxButton v-perm="'system:apikey:sync'" variant="primary" @click="openRouteSync"
            >同步 API 路由
          </LxButton>
        </template>
      </template>
    </LxPageHeader>

    <div aria-label="API Key 视图" class="ak-tabs" role="tablist">
      <button
        :aria-selected="activeTab === 'keys'"
        :class="{ 'is-active': activeTab === 'keys' }"
        class="ak-tab"
        role="tab"
        type="button"
        @click="switchTab('keys')"
      >
        密钥列表
        <span>{{ table.total.value }}</span>
      </button>
      <button
        :aria-selected="activeTab === 'routes'"
        :class="{ 'is-active': activeTab === 'routes' }"
        class="ak-tab"
        role="tab"
        type="button"
        @click="switchTab('routes')"
      >
        API 路由
        <span>{{ routeTable.total.value }}</span>
      </button>
    </div>

    <section v-if="activeTab === 'keys'" class="ak-sheet" role="tabpanel">
      <div aria-label="API Key 筛选" class="ak-toolbar" role="search">
        <LxInput
          v-model="keyKeyword"
          aria-label="搜索 API Key"
          clearable
          placeholder="搜索客户编码、客户名称、AppKey 或联系人"
          @keyup.enter="applyKeyFilters"
        />
        <LxSelect
          v-model="keyStatus"
          :disabled="table.loading.value"
          :options="[
            { value: '', label: '全部状态' },
            { value: '1', label: '启用' },
            { value: '0', label: '禁用' },
          ]"
          label="客户状态"
        />
        <LxSelect
          v-model="keyBindStatus"
          :disabled="table.loading.value"
          :options="[
            { value: '', label: '全部绑定' },
            { value: '1', label: '已绑定' },
            { value: '0', label: '未绑定' },
          ]"
          label="绑定状态"
        />
        <LxButton :loading="table.loading.value" variant="secondary" @click="applyKeyFilters"
          >查询
        </LxButton>
        <LxButton :disabled="table.loading.value" variant="ghost" @click="resetKeyFilters"
          >重置
        </LxButton>
        <span class="ak-toolbar__count">共 {{ table.total.value }} 条</span>
      </div>

      <div v-if="table.error.value" class="ak-error">
        <span>API-Key 列表加载失败，请重试。</span>
        <LxButton size="sm" variant="secondary" @click="loadKeys">重新加载</LxButton>
      </div>

      <LxDataTable
        :columns="keyColumns"
        :loading="table.loading.value"
        :row-key="(row: ApiKeyItem) => row.id"
        :rows="table.rows.value"
        density="compact"
        :filtered="hasKeyFilters"
        :empty-text="
          hasKeyFilters
            ? '没有匹配的 API Key，请调整查询条件'
            : '还没有 API Key，点击右上角“新建 API Key”创建并同步到 APISIX'
        "
        label="API Key 列表"
        :sorts="table.sorts.value"
        scroll-memory-key="apikey-keys"
        @sort-change="table.changeSort"
      >
        <template #customer="{ row }">
          <div class="ak-customer">
            <strong>{{ row.customerName }}</strong>
            <small
              >{{ row.customerCode }}
              <template v-if="row.customerType"> · {{ row.customerType }}</template>
            </small>
          </div>
        </template>
        <template #appKey="{ row }">
          <button
            class="ak-copy"
            title="复制 AppKey"
            type="button"
            @click="copyText(row.appKey, 'AppKey')"
          >
            <code>{{ row.appKey }}</code>
          </button>
        </template>
        <template #status="{ row }">
          <div class="ak-status-stack">
            <LxStatusTag
              :label="row.status === 1 ? '启用' : '禁用'"
              :status="row.status === 1 ? 'ACTIVE' : 'DISABLED'"
            />
            <LxStatusTag
              :label="syncLabel(row.syncStatus)"
              :status="syncTagStatus(row.syncStatus)"
            />
          </div>
        </template>
        <template #bind="{ row }">
          <span :class="{ 'ak-muted': row.bindStatus !== 1 }">{{ bindText(row) }}</span>
        </template>
        <template #tenant="{ row }">
          <span class="ak-mono">{{ row.tenantCode || '—' }}</span>
        </template>
        <template #contact="{ row }">
          <div class="ak-customer">
            <span>{{ row.contactPerson || '—' }}</span>
            <small v-if="row.region">{{ row.region }}</small>
          </div>
        </template>
        <template #actions="{ row }">
          <div class="ak-actions" @click.stop>
            <LxButton
              v-perm="'system:apikey:update'"
              size="sm"
              variant="ghost"
              @click="openEditKey(row)"
              >编辑
            </LxButton>
            <LxButton
              v-perm="'system:apikey:authorize'"
              size="sm"
              variant="ghost"
              @click="openAuthorize(row)"
              >API 授权
            </LxButton>
            <div class="ak-menu-wrap">
              <LxButton
                :aria-expanded="openMenuId === row.id"
                size="sm"
                variant="ghost"
                @click="toggleMenu(row.id, $event)"
                >更多
                <LxIcon :size="13" name="chevronDown" />
              </LxButton>
              <div v-if="openMenuId === row.id" :style="menuStyle" class="ak-menu" role="menu">
                <button role="menuitem" type="button" @click="openCredential(row)">凭证</button>
                <button
                  v-perm="'system:apikey:update'"
                  role="menuitem"
                  type="button"
                  @click="rotateSecret(row)"
                >
                  更新副本
                </button>
                <button
                  v-perm="'system:apikey:update'"
                  role="menuitem"
                  type="button"
                  @click="openBind(row)"
                >
                  {{ row.bindStatus === 1 ? '更换绑定用户' : '绑定用户' }}
                </button>
                <button
                  v-if="row.bindStatus === 1"
                  v-perm="'system:apikey:update'"
                  role="menuitem"
                  type="button"
                  @click="unbind(row)"
                >
                  解绑
                </button>
                <button
                  v-perm="'system:apikey:update'"
                  role="menuitem"
                  type="button"
                  @click="toggleStatus(row)"
                >
                  {{ row.status === 1 ? '禁用' : '启用' }}
                </button>
                <button v-if="canDebug" role="menuitem" type="button" @click="openDebug(row)">
                  签名工具 / 请求调试
                </button>
                <button
                  v-perm="'system:apikey:sync'"
                  role="menuitem"
                  type="button"
                  @click="syncKey(row)"
                >
                  重新同步
                </button>
                <button
                  v-perm="'system:apikey:delete'"
                  class="is-danger"
                  role="menuitem"
                  type="button"
                  @click="removeKey(row)"
                >
                  删除
                </button>
              </div>
            </div>
          </div>
        </template>
      </LxDataTable>
      <LxPagination
        v-model:page="table.pageNum.value"
        v-model:size="table.pageSize.value"
        :total="table.total.value"
        @change="table.load"
      />
    </section>

    <section v-else class="ak-sheet" role="tabpanel">
      <div aria-label="API 路由筛选" class="ak-toolbar" role="search">
        <LxInput
          v-model="routeKeyword"
          aria-label="搜索 API 路由"
          clearable
          placeholder="搜索路由标识、名称或路径"
          @keyup.enter="applyRouteFilters"
        />
        <LxSelect
          v-model="routeStatus"
          :disabled="routeTable.loading.value"
          :options="[
            { value: '', label: '全部状态' },
            { value: 'ACTIVE', label: '启用' },
            { value: 'DISABLED', label: '停用' },
          ]"
          label="路由状态"
        />
        <LxButton :loading="routeTable.loading.value" variant="secondary" @click="applyRouteFilters"
          >查询
        </LxButton>
        <LxButton :disabled="routeTable.loading.value" variant="ghost" @click="resetRouteFilters"
          >重置
        </LxButton>
        <span class="ak-toolbar__count">共 {{ routeTable.total.value }} 条</span>
      </div>
      <p class="ak-hint">
        路由由全局 OpenAPI 路由表维护。点击“同步 API 路由”写入 APISIX：启用
        <code>hmac-auth + acl</code>，停用路由同步为 <code>status=0</code>，可选清理表外 managed
        路由。
      </p>

      <div v-if="routeTable.error.value" class="ak-error">
        <span>API 路由加载失败，请重试。</span>
        <LxButton size="sm" variant="secondary" @click="loadRoutes">重新加载</LxButton>
      </div>

      <div class="ak-route-table">
        <LxDataTable
          :columns="routeColumns"
          :loading="routeTable.loading.value"
          :row-key="(row: OpenApiRoute) => row.id"
          :rows="routeTable.rows.value"
          density="compact"
          :filtered="hasRouteFilters"
          :empty-text="
            hasRouteFilters
              ? '没有匹配的 OpenAPI 路由，请调整查询条件'
              : '还没有 OpenAPI 路由，点击右上角“新建 API 路由”配置接口'
          "
          label="API 路由列表"
          :sorts="routeTable.sorts.value"
          scroll-memory-key="apikey-routes"
          @sort-change="routeTable.changeSort"
        >
          <template #acl="{ row }">
            <LxStatusTag
              :label="row.aclEnabled ? '已启用' : '未启用'"
              :status="row.aclEnabled ? 'ACTIVE' : 'DISABLED'"
            />
          </template>
          <template #routeStatus="{ row }">
            <LxStatusTag :status="row.status" />
          </template>
          <template #routeSync="{ row }">
            <LxStatusTag
              :label="syncLabel(row.syncStatus)"
              :status="syncTagStatus(row.syncStatus)"
            />
          </template>
          <template #routeActions="{ row }">
            <div class="table-actions">
              <LxButton
                v-perm="'system:apikey:update'"
                size="sm"
                variant="ghost"
                @click="openEditRoute(row)"
                >编辑
              </LxButton>
              <LxButton
                v-perm="'system:apikey:delete'"
                size="sm"
                variant="danger"
                @click="removeRoute(row)"
                >删除
              </LxButton>
            </div>
          </template>
        </LxDataTable>
        <LxPagination
          v-model:page="routeTable.pageNum.value"
          v-model:size="routeTable.pageSize.value"
          :total="routeTable.total.value"
          @change="routeTable.load"
        />
      </div>
    </section>

    <ApiKeyFormDialog
      v-model:open="formOpen"
      :initial="editingItem"
      :mode="formMode"
      :saving="formSaving"
      :server-error="formError"
      @submit="submitKeyForm"
    />

    <LxDialog v-model:open="secretOpen" title="凭证 Secret（仅展示一次）" width="560px">
      <div v-if="secretResult" class="ak-secret">
        <p class="ak-secret__warning">
          {{
            secretResult.message || 'Secret 仅展示一次，关闭后无法再次查询。请立即复制并妥善保存。'
          }}
        </p>
        <div class="ak-secret__row">
          <span>AppKey</span>
          <code>{{ secretResult.appKey }}</code>
          <LxButton size="sm" variant="secondary" @click="copyText(secretResult.appKey, 'AppKey')"
            >复制
          </LxButton>
        </div>
        <div class="ak-secret__row">
          <span>Secret</span>
          <code>{{ secretResult.secret }}</code>
          <LxButton size="sm" variant="primary" @click="copyText(secretResult.secret, 'Secret')"
            >复制
          </LxButton>
        </div>
      </div>
      <template #footer>
        <LxButton variant="primary" @click="secretOpen = false">我已保存 Secret</LxButton>
      </template>
    </LxDialog>

    <LxDialog
      v-model:open="credentialOpen"
      description="APISIX Consumer 与 HMAC 凭证由系统自动维护；Secret 永不通过查询接口返回。"
      title="凭证信息"
      width="560px"
    >
      <div v-if="credentialLoading" class="ak-loading">正在加载凭证信息…</div>
      <div v-else-if="credential" class="ak-kv">
        <div>
          <span>AppKey</span><code>{{ credential.appKey }}</code>
        </div>
        <div>
          <span>Consumer username</span><code>{{ credential.consumerUsername }}</code>
        </div>
        <div>
          <span>Credential ID</span><code>{{ credential.credentialId }}</code>
        </div>
        <div>
          <span>HMAC keyId</span><code>{{ credential.credentialKeyId }}</code>
        </div>
        <div>
          <span>绑定用户</span
          ><span>{{ credential.bindNickname || credential.bindUsername || '未绑定' }}</span>
        </div>
        <div>
          <span>同步状态</span>
          <LxStatusTag
            :label="syncLabel(credential.syncStatus)"
            :status="syncTagStatus(credential.syncStatus)"
          />
        </div>
        <div>
          <span>最近同步</span><span>{{ formatTime(credential.lastSyncAt) }}</span>
        </div>
        <div>
          <span>Secret</span
          ><span class="ak-muted">已加密保存，不展示；如需重置请使用“更新副本”</span>
        </div>
        <div v-if="credential.syncMessage">
          <span>同步信息</span><span>{{ credential.syncMessage }}</span>
        </div>
      </div>
    </LxDialog>

    <LxDialog
      v-model:open="bindOpen"
      :description="`将 ${bindTarget?.customerName || ''} 的 AppKey 绑定到当前租户启用用户；绑定后才具备访问资格。`"
      title="绑定用户"
      width="520px"
    >
      <div class="ak-bind">
        <div class="ak-bind__target">
          <span>AppKey</span>
          <code>{{ bindTarget?.appKey }}</code>
        </div>
        <label class="ak-field">
          <span>选择用户</span>
          <LxSelect
            v-model="bindUserId"
            :disabled="bindLoading"
            :options="bindUserOptions"
            filterable
            label="绑定用户"
            placeholder="搜索昵称或用户名"
          />
        </label>
        <p v-if="!bindLoading && bindUsers.length === 0" class="ak-muted">
          当前租户没有启用状态的用户，请先到用户管理创建或启用用户。
        </p>
      </div>
      <template #footer>
        <LxButton :disabled="bindSaving" variant="ghost" @click="bindOpen = false">取消</LxButton>
        <LxButton
          :disabled="bindLoading || !bindUserId"
          :loading="bindSaving"
          variant="primary"
          @click="saveBind"
          >确认绑定
        </LxButton>
      </template>
    </LxDialog>

    <ApiKeyAuthorizeDialog
      v-model:open="authorizeOpen"
      :app-key="authorizeTarget?.appKey"
      :authorized-ids="authorizeIds"
      :customer-name="authorizeTarget?.customerName"
      :routes="authorizeRoutes"
      :saving="authorizeSaving || authorizeLoading"
      @save="saveAuthorize"
    />

    <OpenApiRouteFormDialog
      v-model:open="routeFormOpen"
      :initial="editingRoute"
      :mode="routeFormMode"
      :saving="routeSaving"
      :server-error="routeError"
      @submit="submitRouteForm"
    />

    <LxDialog
      v-model:open="routeSyncOpen"
      :dismissible="!routeSyncSaving"
      description="按全局 OpenAPI 路由表创建或校准 APISIX 路由，并为每条路由启用 ACL。"
      title="同步 API 路由"
      width="640px"
    >
      <div class="ak-sync">
        <div class="ak-sync__warning">
          <strong>启用 ACL 后，未授权 AppKey 将无法调用对应接口。</strong>
          <p>请确认已完成 API 授权，或已通知调用方；未授权请求将由 APISIX 网关直接返回 403。</p>
        </div>
        <label class="ak-check">
          <input v-model="routeSyncCleanup" type="checkbox" />
          <span
            >清理已下线路由（删除 APISIX 中带
            <code>lucidx-managed=true</code> 但表内不存在的路由）</span
          >
        </label>
        <label class="ak-check ak-check--required">
          <input v-model="routeSyncConfirm" type="checkbox" />
          <span>我已知晓启用 ACL 后的影响，确认继续同步</span>
        </label>

        <div v-if="routeSyncResult" class="ak-sync__result">
          <div class="ak-sync__stats">
            <span
              >总计 <strong>{{ routeSyncResult.total }}</strong></span
            >
            <span
              >新建 <strong>{{ routeSyncResult.createdCount }}</strong></span
            >
            <span
              >更新 <strong>{{ routeSyncResult.updatedCount }}</strong></span
            >
            <span
              >停用 <strong>{{ routeSyncResult.disabledCount }}</strong></span
            >
            <span
              >清理 <strong>{{ routeSyncResult.deletedCount }}</strong></span
            >
            <span :class="{ 'is-danger': routeSyncResult.failedCount > 0 }">
              失败 <strong>{{ routeSyncResult.failedCount }}</strong>
            </span>
          </div>
          <ul v-if="routeSyncResult.errors.length" class="ak-sync__errors">
            <li v-for="error in routeSyncResult.errors" :key="`${error.routeKey}-${error.message}`">
              <code>{{ error.routeKey }}</code>：{{ error.message }}
            </li>
          </ul>
          <p v-else class="ak-sync__ok">全部路由同步成功，消费者标签已重新校准。</p>
        </div>
      </div>
      <template #footer>
        <LxButton :disabled="routeSyncSaving" variant="ghost" @click="routeSyncOpen = false"
          >关闭
        </LxButton>
        <LxButton
          :disabled="!routeSyncConfirm"
          :loading="routeSyncSaving"
          variant="primary"
          @click="runRouteSync"
          >开始同步
        </LxButton>
      </template>
    </LxDialog>

    <ApiKeyDebugDialog v-model:open="debugOpen" :item="debugTarget" />

    <LxDialog
      v-model:open="confirmOpen"
      :dismissible="!confirming"
      :title="confirmTitle"
      width="480px"
    >
      <p class="ak-confirm__text">{{ confirmDescription }}</p>
      <template #footer>
        <LxButton :disabled="confirming" variant="ghost" @click="confirmOpen = false"
          >取消
        </LxButton>
        <LxButton :loading="confirming" variant="danger" @click="runConfirm">确认</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
.ak-page {
  display: grid;
  gap: var(--c-s4);
}

.ak-tabs {
  display: flex;
  overflow-x: auto;
  gap: var(--c-s1);
  border-bottom: 1px solid var(--c-line);
}

.ak-tab {
  position: relative;
  display: inline-flex;
  padding: 10px 14px;
  align-items: center;
  gap: 8px;
  flex: 0 0 auto;
  border: 0;
  background: transparent;
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
  font-weight: 500;
  cursor: pointer;

  span {
    display: inline-flex;
    min-width: 22px;
    height: 20px;
    padding: 0 6px;
    align-items: center;
    justify-content: center;
    border-radius: 999px;
    background: var(--c-sunken);
    color: var(--c-ink-500);
    font-size: 12px;
  }

  &.is-active {
    color: var(--c-ink-900);

    &::after {
      position: absolute;
      right: 10px;
      bottom: -1px;
      left: 10px;
      height: 2px;
      border-radius: 2px;
      background: var(--c-ink-900);
      content: '';
    }
  }

  &:focus-visible {
    outline: 2px solid var(--c-brand-500);
    outline-offset: 2px;
  }
}

.ak-sheet {
  display: grid;
  gap: var(--c-s3);
  padding: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-lg);
  background: var(--c-paper);
}

.ak-toolbar {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s2);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);

  > :first-child {
    width: min(360px, 100%);
  }

  :deep(.lx-select-trigger) {
    width: 150px;
  }
}

.ak-toolbar__count {
  margin-left: auto;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.ak-hint {
  margin: 0;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  line-height: 1.6;

  code {
    font-family: var(--c-font-mono);
    font-size: 12px;
  }
}

.ak-error {
  display: flex;
  padding: var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.ak-customer {
  display: grid;
  gap: 2px;

  strong {
    color: var(--c-ink-900);
    font-weight: 550;
  }

  small {
    color: var(--c-ink-500);
    font-size: 12px;
  }
}

.ak-copy {
  max-width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--c-ink-700);
  font-family: var(--c-font-mono);
  font-size: 12px;
  text-align: left;
  cursor: pointer;

  &:hover {
    color: var(--c-brand-600);
    text-decoration: underline;
  }
}

.ak-status-stack {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.ak-mono {
  font-family: var(--c-font-mono);
  font-size: 12px;
}

.ak-muted {
  color: var(--c-ink-500);
}

.ak-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}

.ak-menu-wrap {
  position: relative;
}

.ak-menu {
  position: fixed;
  z-index: var(--c-z-popover);
  display: grid;
  min-width: 168px;
  max-height: calc(100dvh - 24px);
  overflow: auto;
  padding: 6px;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
  box-shadow: var(--c-e2);

  button {
    padding: 8px 10px;
    border: 0;
    border-radius: var(--c-r-sm);
    background: transparent;
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    text-align: left;
    cursor: pointer;

    &:hover {
      background: var(--c-hover);
      color: var(--c-ink-900);
    }

    &.is-danger {
      color: var(--c-danger-fg);
    }
  }
}

.ak-secret {
  display: grid;
  gap: var(--c-s3);
}

.ak-secret__warning {
  margin: 0;
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
  font-size: var(--c-text-sm);
  line-height: 1.6;
}

.ak-secret__row {
  display: grid;
  align-items: center;
  gap: var(--c-s2);
  grid-template-columns: 72px minmax(0, 1fr) auto;

  > span {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  code {
    overflow: auto;
    padding: 8px 10px;
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
    color: var(--c-ink-900);
    font-family: var(--c-font-mono);
    font-size: 12px;
    white-space: nowrap;
  }
}

.ak-loading {
  padding: var(--c-s6);
  color: var(--c-ink-500);
  text-align: center;
}

.ak-kv {
  display: grid;
  gap: var(--c-s1);

  > div {
    display: grid;
    padding: 10px 0;
    align-items: center;
    gap: var(--c-s3);
    grid-template-columns: 148px minmax(0, 1fr);
    border-bottom: 1px solid var(--c-line);

    &:last-child {
      border-bottom: 0;
    }

    > span:first-child {
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }
  }

  code {
    overflow-wrap: anywhere;
    color: var(--c-ink-900);
    font-family: var(--c-font-mono);
    font-size: 12px;
  }
}

.ak-bind {
  display: grid;
  gap: var(--c-s4);
}

.ak-bind__target {
  display: grid;
  gap: 4px;
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);

  span {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  code {
    font-family: var(--c-font-mono);
    font-size: var(--c-text-md);
  }
}

.ak-field {
  display: grid;
  gap: 6px;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.ak-sync {
  display: grid;
  gap: var(--c-s4);
}

.ak-sync__warning {
  padding: var(--c-s4);
  border: 1px solid var(--c-warning-fg);
  border-radius: var(--c-r-md);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);

  strong {
    display: block;
    margin-bottom: 6px;
    font-size: var(--c-text-lg);
  }

  p {
    margin: 0;
    font-size: var(--c-text-sm);
    line-height: 1.6;
  }
}

.ak-check {
  display: flex;
  align-items: flex-start;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  line-height: 1.6;
  cursor: pointer;

  input {
    margin-top: 4px;
    accent-color: var(--c-brand-600);
  }

  code {
    font-family: var(--c-font-mono);
    font-size: 12px;
  }

  &--required {
    font-weight: 500;
  }
}

.ak-sync__result {
  display: grid;
  gap: var(--c-s3);
  padding: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);
}

.ak-sync__stats {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s3);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  strong {
    color: var(--c-ink-900);
    font-variant-numeric: tabular-nums;
  }

  .is-danger,
  .is-danger strong {
    color: var(--c-danger-fg);
  }
}

.ak-sync__errors {
  display: grid;
  max-height: 180px;
  margin: 0;
  padding-left: 18px;
  gap: 6px;
  overflow: auto;
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
  line-height: 1.6;

  code {
    font-family: var(--c-font-mono);
    font-size: 12px;
  }
}

.ak-sync__ok {
  margin: 0;
  color: var(--c-success-fg);
  font-size: var(--c-text-sm);
}

.ak-confirm__text {
  margin: 0;
  color: var(--c-ink-700);
  font-size: var(--c-text-lg);
  line-height: 1.7;
}

@media (max-width: 767px) {
  .ak-toolbar {
    align-items: stretch;

    > :first-child,
    :deep(.lx-select-trigger) {
      width: 100%;
    }

    :deep(.lx-button) {
      flex: 1;
    }
  }

  .ak-toolbar__count {
    margin-left: 0;
  }

  .ak-sheet {
    padding: var(--c-s3);
  }

  .ak-secret__row,
  .ak-kv > div {
    grid-template-columns: 1fr;
  }

  .ak-page :deep(.lx-data-table__table),
  .ak-page :deep(thead),
  .ak-page :deep(tbody) {
    display: block;
  }

  .ak-page :deep(thead tr) {
    display: none;
  }

  .ak-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas:
      'customer status'
      'appkey bind'
      'tenant contact'
      'updated updated'
      'actions actions';
    gap: var(--c-s2);
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }

  .ak-page :deep(tbody td) {
    display: block;
    width: auto !important;
    min-width: 0 !important;
    height: auto;
    padding: 0;
    border: 0;
    white-space: normal;
    overflow-wrap: anywhere;
  }

  .ak-page :deep(tbody td[data-column='customer']) {
    grid-area: customer;
  }
  .ak-page :deep(tbody td[data-column='appKey']) {
    grid-area: appkey;
  }
  .ak-page :deep(tbody td[data-column='status']) {
    grid-area: status;
    justify-self: end;
  }
  .ak-page :deep(tbody td[data-column='bind']) {
    grid-area: bind;
    justify-self: end;
  }
  .ak-page :deep(tbody td[data-column='tenant']) {
    grid-area: tenant;
  }
  .ak-page :deep(tbody td[data-column='contact']) {
    grid-area: contact;
    justify-self: end;
  }
  .ak-page :deep(tbody td[data-column='updatedAt']) {
    grid-area: updated;
    color: var(--c-ink-500);
  }
  .ak-page :deep(tbody td[data-column='actions']) {
    grid-area: actions;
  }

  .ak-page :deep(tbody td[data-column='routeKey']) {
    grid-area: customer;
  }
  .ak-page :deep(tbody td[data-column='routeName']) {
    grid-area: appkey;
  }
  .ak-page :deep(tbody td[data-column='method']) {
    grid-area: status;
    justify-self: end;
  }
  .ak-page :deep(tbody td[data-column='uri']) {
    grid-area: bind;
  }
  .ak-page :deep(tbody td[data-column='upstream']) {
    grid-area: tenant;
  }
  .ak-page :deep(tbody td[data-column='acl']) {
    grid-area: status;
    justify-self: end;
  }
  .ak-page :deep(tbody td[data-column='routeStatus']) {
    grid-area: contact;
  }
  .ak-page :deep(tbody td[data-column='routeSync']) {
    grid-area: updated;
    justify-self: end;
  }
  .ak-route-table :deep(tbody td[data-column='acl']) {
    display: none;
  }

  .ak-page :deep(.ak-actions) {
    justify-content: flex-end;
    flex-wrap: wrap;
    border-top: 1px solid var(--c-line);
    padding-top: var(--c-s2);
  }

  .ak-page :deep(.ak-menu) {
    max-height: calc(100dvh - var(--c-s6));
  }

  .ak-page :deep(.lx-pagination) {
    padding-top: var(--c-s3);
  }
}
</style>
