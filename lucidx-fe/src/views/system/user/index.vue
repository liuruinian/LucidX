<script lang="ts" setup>
import { computed, onMounted, ref, watch } from 'vue';
import { deleteUser, getUser, getUserPage, exportUsers } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useTable } from '@/composables/useTable';
import { toast } from '@/composables/useToast';
import { useAuthStore } from '@/stores/auth';
import type { User } from '@/types/system';
import UserFormDialog from './components/UserFormDialog.vue';
import UserMembershipDialog from './components/UserMembershipDialog.vue';
import UserOidcBindingDialog from './components/UserOidcBindingDialog.vue';
import UserRolesDialog from './components/UserRolesDialog.vue';
import UserPasswordDialog from './components/UserPasswordDialog.vue';
import { userError } from './userValidation';

defineOptions({ name: 'UserView' });

const auth = useAuthStore();
const ready = ref(false);
const serverReadOnly = ref(false);
const used = ref<number>();
const maximum = ref<number>();
const table = ref<{ getScrollElement: () => HTMLElement | undefined }>();
let request = 0;
const {
  rows,
  total,
  loading,
  error,
  pageNum,
  pageSize,
  filters,
  sorts,
  load,
  applyFilters,
  changeSort,
} = useTable<User>({
  urlKey: 'user',
  fetchData: async (query) => {
    const seq = ++request;
    const result = await getUserPage(query);
    if (seq === request) {
      serverReadOnly.value = result.readOnly === true;
      used.value = result.usedAccounts == null ? undefined : Number(result.usedAccounts);
      maximum.value = result.maxUsers ?? undefined;
      ready.value = true;
    }
    return result;
  },
});
const keyword = ref(String(filters.value.keyword ?? ''));
const status = ref(String(filters.value.status ?? ''));
const dialogOpen = ref(false);
const editingUser = ref<User>();
const exporting = ref(false);
const exportError = ref('');
const roleUser = ref<User>();
const passwordUser = ref<User>();
const membershipOpen = ref(false);
const membershipUser = ref<User>();
const oidcOpen = ref(false);
const oidcUser = ref<User>();
const deleteTarget = ref<User>();
const deleting = ref(false);
const deleteError = ref('');
const detailTarget = ref<User>();
const detail = ref<User>();
const detailError = ref('');
let detailRequest = 0;
const overview = computed(
  () =>
    serverReadOnly.value ||
    (auth.profile?.tenantCode.toLowerCase() === 'platform' &&
      !auth.actingTenantCode &&
      auth.roles.some((role) => /^(?:ROLE_)?ADMIN$/i.test(role))),
);
const full = computed(
  () => used.value != null && maximum.value != null && used.value >= maximum.value,
);
const locked = computed(() => loading.value || !!error.value || !ready.value || deleting.value);
const roleReadOnly = computed(() => overview.value || !auth.hasPermission('system:user:update'));
const pendingFilters = computed(
  () =>
    keyword.value.trim() !== (filters.value.keyword ?? '') ||
    status.value !== (filters.value.status ?? ''),
);
const hasFilters = computed(() =>
  Object.values(filters.value).some((value) => String(value ?? '').trim().length > 0),
);

watch(filters, (current) => {
  keyword.value = String(current.keyword ?? '');
  status.value = String(current.status ?? '');
});
const hiddenNewUser = ref('');

watch([pageNum, pageSize, filters], () => {
  const scroll = table.value?.getScrollElement();
  if (scroll) scroll.scrollTop = 0;
});

const columns = computed<LxColumn<User>[]>(() => [
  ...(overview.value
    ? [
        {
          id: 'tenant',
          header: '所属租户',
          slot: 'tenant',
          width: 162,
          sortable: true,
          sortField: 'tenant_name',
        },
      ]
    : []),
  {
    id: 'username',
    header: '用户名 / 昵称',
    slot: 'identity',
    width: 165,
    sortable: true,
    sortField: 'username',
  },
  { id: 'contact', header: '邮箱 / 手机号', slot: 'contact', width: 199 },
  { id: 'membership', header: '主部门 / 岗位', slot: 'membership', width: 147 },
  { id: 'status', header: '状态', width: 74, slot: 'status', sortable: true, sortField: 'status' },
  { id: 'actions', header: '操作', slot: 'actions', width: 'auto' },
]);

function contact(user: User, key: 'email' | 'mobile') {
  const access = user.fieldAccess?.[key]?.read;
  if (access !== 'RAW' && access !== 'MASKED') return '无查看权限';
  return user[key] || '未填写';
}
function isCurrent(user: User) {
  return user.id === auth.profile?.userId;
}

async function reload() {
  if (loading.value) return;
  exportError.value = '';
  try {
    const result = await load();
    if (result && !result.records.length && pageNum.value > 1) {
      pageNum.value = Math.max(1, Math.ceil(Number(result.total) / pageSize.value));
      await load();
    }
  } catch {
    // useTable 保存读取错误，写入已经完成时只重试列表。
  }
}
async function search(reset = false) {
  if (loading.value && !pendingFilters.value && !reset) return;
  if (reset) {
    keyword.value = '';
    status.value = '';
  }
  exportError.value = '';
  hiddenNewUser.value = '';
  try {
    await applyFilters({ keyword: keyword.value.trim(), status: status.value });
  } catch {
    // 列表展示错误与重新加载入口。
  }
}
async function showNewUser() {
  keyword.value = hiddenNewUser.value;
  status.value = '';
  await search();
}
async function openDetail(user: User) {
  const current = ++detailRequest;
  detailTarget.value = user;
  detail.value = undefined;
  detailError.value = '';
  try {
    const record = await getUser(user.id);
    if (current !== detailRequest) return;
    if (record.id !== user.id) throw new Error('用户信息已变化，请重新加载。');
    detail.value = record;
  } catch (cause) {
    if (current === detailRequest)
      detailError.value = userError(cause, '用户详情读取失败，请重试。');
  }
}
function closeDetail() {
  detailRequest++;
  detailTarget.value = detail.value = undefined;
}
function openEditor(user?: User) {
  if (locked.value || overview.value || (!user && full.value)) return;
  editingUser.value = user;
  dialogOpen.value = true;
}
async function savedUser(username?: string) {
  toast(username ? '用户已创建' : '用户已更新', { type: 'success' });
  if (username) pageNum.value = 1;
  await reload();
  hiddenNewUser.value =
    username && !rows.value.some((item) => item.username === username) ? username : '';
}

function openMembership(row: User) {
  membershipUser.value = row;
  membershipOpen.value = true;
}
function openOidc(row: User) {
  oidcUser.value = row;
  oidcOpen.value = true;
}

async function exportVisibleUsers() {
  if (exporting.value || locked.value || overview.value || Number(total.value) > 1000) return;
  exporting.value = true;
  exportError.value = '';
  try {
    const blob = await exportUsers(
      String(filters.value.keyword ?? ''),
      String(filters.value.status ?? ''),
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'users.csv';
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    toast('已开始下载当前查询结果', { type: 'success' });
  } catch (cause) {
    exportError.value = userError(cause, '用户导出失败，请检查导出权限后重试');
  } finally {
    exporting.value = false;
  }
}
async function rolesSaved() {
  roleUser.value = undefined;
  toast('角色已更新，请重新登录。', { type: 'success' });
  await reload();
}
function passwordSaved() {
  passwordUser.value = undefined;
  toast('登录密码已重置。', { type: 'success' });
}
function askDelete(user: User) {
  if (locked.value || overview.value || isCurrent(user)) return;
  deleteTarget.value = user;
  deleteError.value = '';
}
async function remove() {
  const target = deleteTarget.value;
  if (!target || locked.value || overview.value || isCurrent(target)) return;
  deleting.value = true;
  try {
    await deleteUser(target.id);
    deleteTarget.value = undefined;
    toast('用户已删除，请重新登录。', { type: 'success' });
    await reload();
  } catch (cause) {
    deleteError.value = userError(cause, '未确认删除结果，请刷新列表核对。');
  } finally {
    deleting.value = false;
  }
}

onMounted(reload);
</script>

<template>
  <div class="user-page">
    <LxPageHeader
      title="用户管理"
      :subtitle="
        overview
          ? '全租户只读视图。请在目标企业中维护账号、组织归属和角色。'
          : '维护本租户用户、角色、组织归属和企业登录身份。'
      "
    >
      <template #actions>
        <span
          v-if="!error && !overview && used != null"
          class="quota"
          :class="{ 'is-full': full }"
          title="停用账号仍占用名额，删除后释放"
        >
          {{ full ? '额度已满' : '账号' }} {{ used }} / {{ maximum ?? '不限' }}
        </span>
        <LxButton
          aria-label="刷新用户列表"
          title="刷新用户列表"
          icon-only
          :disabled="loading"
          @click="reload"
        >
          <LxIcon name="refresh" :size="16" />
        </LxButton>
        <template v-if="!overview">
          <LxButton
            v-perm="'system:user:export'"
            :loading="exporting"
            :disabled="locked || Number(total) > 1000 || Number(total) === 0"
            title="导出已查询的全部匹配用户，最多 1000 条"
            variant="secondary"
            @click="exportVisibleUsers"
            >导出用户</LxButton
          >
          <LxButton
            v-perm="'system:user:create'"
            :disabled="locked || full"
            variant="primary"
            @click="openEditor()"
            >新建用户</LxButton
          >
        </template>
      </template>
    </LxPageHeader>
    <LxFilterBar :loading="loading && !pendingFilters" @reset="search(true)" @search="search()">
      <LxInput
        v-model="keyword"
        aria-label="用户关键字"
        clearable
        :placeholder="overview ? '用户名、昵称或所属租户' : '用户名或昵称'"
      />
      <LxSelect
        v-model="status"
        :options="[
          { value: '', label: '全部状态' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
        label="用户状态"
      />
    </LxFilterBar>
    <div v-if="error" class="page-error" role="alert">
      <span>用户列表加载失败，已暂停操作。</span>
      <LxButton size="sm" @click="reload">重新加载</LxButton>
    </div>
    <template v-else>
      <p v-if="!overview && full" class="notice">
        账号额度已满。停用账号仍占用名额，删除后释放，也可联系平台管理员调整额度。
      </p>
      <p
        v-if="!overview && pendingFilters && auth.hasPermission('system:user:export')"
        class="notice"
      >
        有未查询的条件，导出使用上一次查询结果。
      </p>
      <p
        v-if="!overview && Number(total) > 1000 && auth.hasPermission('system:user:export')"
        class="notice"
      >
        导出最多 1000 条，请缩小查询范围。
      </p>
      <p
        v-if="hiddenNewUser && !loading && !rows.some((row) => row.username === hiddenNewUser)"
        class="notice"
      >
        新用户不在当前列表中。<LxButton size="sm" @click="showNewUser">查询新用户</LxButton>
      </p>
      <p v-if="exportError" class="page-error" role="alert">{{ exportError }}</p>
      <LxDataTable
        ref="table"
        :columns="columns"
        :loading="loading"
        :row-key="(row: User) => row.id"
        :rows="rows"
        label="用户列表"
        density="compact"
        :filtered="hasFilters"
        :empty-text="hasFilters ? '暂无匹配的用户' : '暂无用户'"
        :sorts="sorts"
        scroll-memory-key="user"
        @sort-change="changeSort"
      >
        <template #tenant="{ row }">
          <div class="pair">
            <span>{{ row.tenantName || '—' }}</span>
            <code>{{ row.tenantCode }}</code>
          </div>
        </template>
        <template #identity="{ row }">
          <div class="pair">
            <button
              class="user-link"
              type="button"
              :disabled="locked"
              :aria-label="'查看用户 ' + row.username + ' 的详情'"
              @click="openDetail(row)"
            >
              {{ row.username }}
            </button>
            <span>{{ row.nickname || '未设置昵称' }}</span>
          </div>
        </template>
        <template #contact="{ row }">
          <div class="pair labelled">
            <span class="compact-label">邮箱</span>
            <span :title="contact(row, 'email')">{{ contact(row, 'email') }}</span>
            <span class="compact-label">手机号</span>
            <span :title="contact(row, 'mobile')">{{ contact(row, 'mobile') }}</span>
          </div>
        </template>
        <template #membership="{ row }">
          <div class="pair labelled">
            <span class="compact-label">主部门</span>
            <span>{{ row.primaryDepartmentName || '未归属' }}</span>
            <span class="compact-label">岗位</span>
            <span>{{ row.postNames?.join('、') || '未绑定' }}</span>
          </div>
        </template>
        <template #status="{ row }"><LxStatusTag :status="row.status" /></template>
        <template #actions="{ row }">
          <div class="table-actions">
            <LxButton
              v-if="overview || !auth.hasPermission('system:user:update')"
              :disabled="locked"
              size="sm"
              variant="ghost"
              @click="openDetail(row)"
              >查看详情</LxButton
            >
            <LxButton v-else :disabled="locked" size="sm" variant="ghost" @click="openEditor(row)"
              >编辑</LxButton
            >
            <LxButton
              v-if="auth.hasPermission('system:role:list')"
              :disabled="locked"
              size="sm"
              variant="ghost"
              @click="roleUser = row"
              >{{ roleReadOnly ? '查看角色' : '角色' }}</LxButton
            >
            <template v-if="!overview">
              <LxButton
                v-perm="'system:user:assign-membership'"
                :disabled="locked"
                size="sm"
                variant="ghost"
                @click="openMembership(row)"
                >组织归属</LxButton
              >
              <LxButton
                v-perm="'system:user:update'"
                :disabled="locked"
                size="sm"
                variant="ghost"
                @click="openOidc(row)"
                >企业身份</LxButton
              >
              <LxButton
                v-perm="'system:user:reset-password'"
                :disabled="locked"
                size="sm"
                variant="ghost"
                @click="passwordUser = row"
                >重置密码</LxButton
              >
              <LxButton
                v-perm="'system:user:delete'"
                :disabled="locked || isCurrent(row)"
                :title="isCurrent(row) ? '不能删除当前登录账号' : undefined"
                size="sm"
                variant="danger"
                @click="askDelete(row)"
                >删除</LxButton
              >
            </template>
          </div>
        </template>
      </LxDataTable>
      <LxPagination
        v-model:page="pageNum"
        v-model:size="pageSize"
        :disabled="loading"
        :total="total"
        @change="reload"
      />
    </template>
    <UserFormDialog
      v-model:open="dialogOpen"
      :user="editingUser"
      :self="!!editingUser && isCurrent(editingUser)"
      @saved="savedUser"
    />
    <UserMembershipDialog v-model:open="membershipOpen" :user="membershipUser" @saved="reload" />
    <UserOidcBindingDialog v-model:open="oidcOpen" :user="oidcUser" @saved="reload" />
    <UserRolesDialog
      v-if="roleUser"
      :key="roleUser.id"
      :user="roleUser"
      :read-only="roleReadOnly"
      @close="roleUser = undefined"
      @saved="rolesSaved"
    />
    <UserPasswordDialog
      v-if="passwordUser"
      :key="passwordUser.id"
      :user="passwordUser"
      @close="passwordUser = undefined"
      @saved="passwordSaved"
    />
    <LxDialog
      :open="!!detailTarget"
      title="用户详情"
      :description="detailTarget?.username"
      @update:open="
        (value) => {
          if (!value) closeDetail();
        }
      "
    >
      <p v-if="detailError" class="page-error" role="alert">
        {{ detailError }}
        <LxButton v-if="detailTarget" size="sm" @click="openDetail(detailTarget)">重试</LxButton>
      </p>
      <p v-else-if="!detail" role="status">正在读取用户详情…</p>
      <dl v-else class="user-details">
        <dt>所属租户</dt>
        <dd>
          {{ detailTarget?.tenantName }} {{ detailTarget?.tenantCode || auth.profile?.tenantCode }}
        </dd>
        <dt>用户名</dt>
        <dd>{{ detail.username }}</dd>
        <dt>昵称</dt>
        <dd>{{ detail.nickname || '—' }}</dd>
        <dt>邮箱</dt>
        <dd>{{ contact(detail, 'email') }}</dd>
        <dt>手机号</dt>
        <dd>{{ contact(detail, 'mobile') }}</dd>
        <dt>主部门</dt>
        <dd>{{ detail.primaryDepartmentName || '未归属' }}</dd>
        <dt>岗位</dt>
        <dd>{{ detail.postNames?.join('、') || '未绑定' }}</dd>
        <dt>状态</dt>
        <dd><LxStatusTag :status="detail.status" /></dd>
      </dl>
      <template #footer><LxButton @click="closeDetail">关闭</LxButton></template>
    </LxDialog>
    <LxDialog
      :open="!!deleteTarget"
      title="删除用户"
      :dismissible="!deleting"
      @update:open="
        (value) => {
          if (!value && !deleting) deleteTarget = undefined;
        }
      "
    >
      <p class="delete-tip">
        确认删除用户「{{ deleteTarget?.username }}」{{ deleteTarget?.nickname || '' }}？
      </p>
      <p class="notice">删除后无法恢复。将清除用户的角色绑定和企业登录身份，当前租户需重新登录。</p>
      <p v-if="deleteError" role="alert" class="page-error">{{ deleteError }}</p>
      <template #footer>
        <LxButton :disabled="deleting" variant="ghost" @click="deleteTarget = undefined"
          >取消</LxButton
        >
        <LxButton :loading="deleting" variant="danger" @click="remove">确认删除</LxButton>
      </template>
    </LxDialog>
  </div>
</template>
<style lang="scss" scoped>
.user-page {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  gap: var(--c-s4);
  container-type: inline-size;
  :deep(.lx-data-table__table) {
    table-layout: fixed;
  }
  :deep(th),
  :deep(td) {
    padding: var(--c-s2);
    white-space: normal;
    overflow-wrap: anywhere;
  }
  :deep(.lx-page-header__actions) {
    flex-wrap: wrap;
  }
  :deep(.lx-pagination__jump .lx-input) {
    width: 88px;
  }
}
.pair {
  display: grid;
  gap: var(--c-s1);
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
}
.pair > :last-child {
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}
.compact-label {
  display: none;
  color: var(--c-ink-500);
}
.user-link {
  color: var(--c-brand-700);
  font-weight: 500;
  line-height: var(--c-lh-snug);
  padding: 0;
  border: 0;
  background: none;
  text-align: left;
  cursor: pointer;
  overflow-wrap: anywhere;
  &:hover {
    text-decoration: underline;
  }
}
.table-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s1);
}
.page-error,
.notice {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s2);
  align-items: center;
  justify-content: space-between;
  padding: var(--c-s3);
  margin: 0;
  border-radius: var(--c-r-md);
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
}
.page-error {
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
}
.notice {
  color: var(--c-warning-fg);
  background: var(--c-warning-bg);
}
.quota {
  font-size: var(--c-text-md);
  color: var(--c-ink-600);
  font-variant-numeric: tabular-nums;
}
.quota.is-full {
  color: var(--c-danger-fg);
}
.user-details {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: var(--c-s3) var(--c-s5);
  margin: 0;
  dt {
    color: var(--c-ink-500);
  }
  dd {
    margin: 0;
    overflow-wrap: anywhere;
  }
}
.delete-tip {
  overflow-wrap: anywhere;
}
@container (max-width:960px) {
  .user-page :deep(.lx-data-table__table) {
    display: block;
    min-width: 0 !important;
  }
  .user-page :deep(thead) {
    position: absolute;
    clip-path: inset(50%);
    width: 1px;
    height: 1px;
    overflow: hidden;
  }
  .user-page :deep(tbody) {
    display: block;
  }
  .user-page :deep(tbody tr) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
    gap: var(--c-s3);
    align-items: center;
    grid-template-areas: 'username tenant status' 'contact membership membership' 'actions actions actions';
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }
  .user-page :deep(td) {
    padding: 0;
    min-width: 0;
    height: auto;
    border: 0;
  }
  .user-page :deep([data-column='username']) {
    grid-area: username;
  }
  .user-page :deep([data-column='tenant']) {
    grid-area: tenant;
  }
  .user-page :deep([data-column='contact']) {
    grid-area: contact;
  }
  .user-page :deep([data-column='membership']) {
    grid-area: membership;
  }
  .user-page :deep([data-column='status']) {
    grid-area: status;
  }
  .user-page :deep([data-column='actions']) {
    grid-area: actions;
  }
  .user-page :deep(.lx-data-table__state) {
    grid-column: 1/-1;
  }
  .pair {
    font-size: var(--c-text-md);
  }
  .labelled {
    grid-template-columns: 3em minmax(0, 1fr);
    column-gap: var(--c-s2);
    align-items: baseline;
    > :last-child {
      font-size: inherit;
      color: inherit;
    }
  }
  .compact-label {
    display: block;
  }
  .table-actions {
    justify-content: flex-end;
  }
}
@container (max-width:530px) {
  .user-page :deep(tbody tr) {
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas: 'username status' 'tenant tenant' 'contact contact' 'membership membership' 'actions actions';
    gap: var(--c-s2);
  }
  .user-page :deep([data-column='tenant']) .pair {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: var(--c-s2);
  }
  .user-page :deep(.lx-page-header__actions) {
    margin-left: 0;
    width: 100%;
    justify-content: flex-end;
  }
  .quota {
    margin-right: auto;
  }
  .table-actions {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    border-top: 1px solid var(--c-line);
    padding-top: var(--c-s2);
    &:has(> :nth-child(5)) {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
    :deep(button) {
      min-height: 36px;
    }
  }
}
@container (max-width: 355px) {
  .quota {
    flex-basis: 100%;
  }
  .user-page :deep(.lx-page-header__actions:has(.quota)) {
    justify-content: flex-start;
  }
}
</style>
