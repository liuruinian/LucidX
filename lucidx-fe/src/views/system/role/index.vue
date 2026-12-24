<script lang="ts" setup>
import { isAxiosError } from 'axios';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { createRole, deleteRole, getRole, getRolePage, updateRole } from '@/api/role';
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
import { toast } from '@/composables/useToast';
import { useTable } from '@/composables/useTable';
import { useAuthStore } from '@/stores/auth';
import type { Role } from '@/types/system';
import RoleDataScopeFields from './components/RoleDataScopeFields.vue';
import RoleGrantDialog from './components/RoleGrantDialog.vue';

defineOptions({ name: 'RoleView' });

const auth = useAuthStore();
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
} = useTable<Role>({
  urlKey: 'role',
  fetchData: getRolePage,
});
const keyword = ref(String(filters.value.keyword ?? ''));
const status = ref(String(filters.value.status ?? ''));
const hasFilters = computed(() =>
  Object.values(filters.value).some((value) => String(value ?? '').trim().length > 0),
);

watch(filters, (current) => {
  keyword.value = String(current.keyword ?? '');
  status.value = String(current.status ?? '');
});
const overview = computed(
  () =>
    rows.value.some((row) => row.readOnly) ||
    (auth.profile?.tenantCode.toLowerCase() === 'platform' &&
      !auth.actingTenantCode &&
      auth.roles.some((role) => /^(?:ROLE_)?ADMIN$/i.test(role))),
);
const dialogOpen = ref(false);
const saving = ref(false);
const editing = ref<Role | null>(null);
const inspecting = computed(
  () => !!editing.value && (overview.value || !auth.hasPermission('system:role:update')),
);
const detailLoading = ref(false);
const detailError = ref('');
const scopeReady = ref(false);
const formError = ref('');
const codeError = ref('');
const nameError = ref('');
const assignTarget = ref<Role | null>(null);
const deleteTarget = ref<Role | null>(null);
const deleting = ref(false);
const deleteError = ref('');
const busy = computed(() => loading.value || saving.value || deleting.value);
const locked = computed(() => busy.value || !!error.value);
let editRequest = 0;

const scopeLabels: Record<string, string> = {
  SELF: '本人',
  DEPT: '主部门',
  DEPT_TREE: '主部门及子部门',
  ALL: '当前租户全部',
  CUSTOM: '指定组织与部门',
};
const scopeOptions = Object.entries(scopeLabels).map(([value, label]) => ({ value, label }));
const statuses = [
  { value: 'ACTIVE', label: '启用' },
  { value: 'DISABLED', label: '停用' },
];
const columns = computed<LxColumn<Role>[]>(() => [
  ...(overview.value
    ? [
        {
          id: 'tenant',
          header: '所属租户',
          width: 152,
          slot: 'tenant',
          sortable: true,
          sortField: 'tenant_name',
        },
      ]
    : []),
  {
    id: 'roleCode',
    header: '角色编码',
    key: 'roleCode',
    width: 163,
    sortable: true,
    sortField: 'role_code',
  },
  {
    id: 'roleName',
    header: '角色名称',
    key: 'roleName',
    width: 146,
    sortable: true,
    sortField: 'role_name',
  },
  {
    id: 'dataScope',
    header: '数据范围',
    key: 'dataScope',
    width: 130,
    slot: 'dataScope',
    sortable: true,
    sortField: 'data_scope',
  },
  {
    id: 'protectedRole',
    header: '受保护',
    width: 75,
    value: (row) => (row.protectedRole ? '是' : '否'),
  },
  { id: 'status', header: '状态', width: 80, slot: 'status', sortable: true, sortField: 'status' },
  { id: 'actions', header: '操作', width: 'auto', slot: 'actions' },
]);

function emptyForm() {
  return {
    roleCode: '',
    roleName: '',
    dataScope: 'SELF',
    scopeOrganizationIds: [] as string[],
    scopeDepartmentIds: [] as string[],
    status: 'ACTIVE',
  };
}
const form = reactive(emptyForm());
const formLocked = computed(() => saving.value || detailLoading.value || !!detailError.value);
const saveDisabled = computed(
  () => formLocked.value || (form.dataScope === 'CUSTOM' && !scopeReady.value),
);
const scopeChanged = computed(
  () =>
    !!editing.value &&
    (editing.value.status !== form.status ||
      editing.value.dataScope !== form.dataScope ||
      form.dataScope === 'CUSTOM'),
);

async function reload() {
  if (loading.value) return;
  try {
    const result = await load();
    if (result && !result.records.length && pageNum.value > 1) {
      pageNum.value = Math.max(1, Math.ceil(Number(result.total) / pageSize.value));
      await load();
    }
  } catch {
    // useTable 在 error 中保留失败原因，列表提供独立重试。
  }
}

async function search(reset = false) {
  if (busy.value) return;
  if (reset) {
    keyword.value = '';
    status.value = '';
  }
  try {
    await applyFilters({ keyword: keyword.value.trim(), status: status.value });
  } catch {
    // 与分页刷新使用同一错误提示。
  }
}

function closeEditor() {
  if (saving.value) return;
  editRequest++;
  dialogOpen.value = false;
}

async function openEditor(row: Role | null) {
  if (locked.value || (!row && overview.value)) return;
  const current = ++editRequest;
  editing.value = row;
  formError.value = codeError.value = nameError.value = detailError.value = '';
  scopeReady.value = false;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
  detailLoading.value = !!row;
  if (!row) return;
  try {
    const detail = await getRole(row.id);
    if (current !== editRequest || !dialogOpen.value) return;
    if (detail.id !== row.id) throw new Error('角色详情已变化，请重新加载');
    Object.assign(form, {
      roleCode: detail.roleCode,
      roleName: detail.roleName,
      dataScope: detail.dataScope,
      status: detail.status,
      scopeOrganizationIds: [...(detail.scopeOrganizationIds ?? [])],
      scopeDepartmentIds: [...(detail.scopeDepartmentIds ?? [])],
    });
  } catch (cause) {
    if (current === editRequest) detailError.value = message(cause, '角色详情读取失败，请重试');
  } finally {
    if (current === editRequest) detailLoading.value = false;
  }
}

function message(cause: unknown, fallback: string) {
  return cause instanceof Error && !isAxiosError(cause) ? cause.message : fallback;
}

async function save() {
  if (!dialogOpen.value || overview.value || inspecting.value || saveDisabled.value) return;
  const roleCode = form.roleCode.trim();
  const roleName = form.roleName.trim();
  formError.value = '';
  codeError.value =
    !editing.value && !/^[A-Z][A-Z0-9_]{2,63}$/.test(roleCode)
      ? '以大写字母开头，使用 3 至 64 位大写字母、数字或下划线。'
      : '';
  nameError.value = !roleName || roleName.length > 64 ? '请输入 1 至 64 个字符的角色名称。' : '';
  if (codeError.value || nameError.value) {
    document.getElementById(codeError.value ? 'role-code' : 'role-name')?.focus();
    return;
  }
  const payload = {
    roleName,
    dataScope: form.dataScope,
    scopeOrganizationIds: form.dataScope === 'CUSTOM' ? [...form.scopeOrganizationIds] : [],
    scopeDepartmentIds: form.dataScope === 'CUSTOM' ? [...form.scopeDepartmentIds] : [],
  };
  if (payload.scopeDepartmentIds.length > 100 || payload.scopeOrganizationIds.length > 100) {
    formError.value = '自定义组织和部门各自最多可选 100 项。';
    return;
  }
  saving.value = true;
  try {
    if (editing.value) {
      await updateRole({ id: editing.value.id, status: form.status, ...payload });
      toast('角色已更新', { type: 'success' });
    } else {
      await createRole({ roleCode, ...payload });
      toast('角色已创建', { type: 'success' });
    }
    dialogOpen.value = false;
    await reload();
  } catch (cause) {
    formError.value = message(cause, '尚未确认保存结果，请刷新角色列表核对。');
  } finally {
    saving.value = false;
  }
}

async function finishAssignment() {
  assignTarget.value = null;
  toast('资源授权已保存，权限已变更，请重新登录。', { type: 'success' });
  await reload();
}

function askDelete(row: Role) {
  if (overview.value || locked.value || row.protectedRole) return;
  deleteTarget.value = row;
  deleteError.value = '';
}

async function remove() {
  const role = deleteTarget.value;
  if (!role || role.protectedRole || overview.value || locked.value) return;
  deleting.value = true;
  deleteError.value = '';
  try {
    await deleteRole(role.id);
    deleteTarget.value = null;
    toast('角色已删除，请重新登录。', { type: 'success' });
    await reload();
  } catch (cause) {
    deleteError.value = message(cause, '尚未确认删除结果，请刷新角色列表核对。');
  } finally {
    deleting.value = false;
  }
}

onMounted(reload);
onBeforeUnmount(() => {
  editRequest++;
});
</script>

<template>
  <div class="role-page">
    <LxPageHeader
      title="角色管理"
      :subtitle="
        overview
          ? '全租户只读视图。使用目标企业的管理员账号登录后可维护角色及授权。'
          : '维护当前租户的角色、数据范围与资源授权。'
      "
    >
      <template #actions>
        <LxButton
          aria-label="刷新角色列表"
          title="刷新角色列表"
          icon-only
          :disabled="busy"
          @click="reload"
        >
          <LxIcon name="refresh" :size="16" />
        </LxButton>
        <LxButton
          v-if="!overview"
          v-perm="'system:role:create'"
          :disabled="locked"
          variant="primary"
          @click="openEditor(null)"
          >新建角色</LxButton
        >
      </template>
    </LxPageHeader>
    <LxFilterBar :loading="busy" @reset="search(true)" @search="search()">
      <LxInput
        v-model="keyword"
        aria-label="角色关键字"
        clearable
        :placeholder="overview ? '角色或租户的编码、名称' : '角色编码或名称'"
      />
      <LxSelect
        v-model="status"
        :options="[{ value: '', label: '全部状态' }, ...statuses]"
        label="角色状态"
      />
    </LxFilterBar>
    <div v-if="error" class="page-error" role="alert">
      <span>角色列表加载失败，已暂停操作。</span>
      <LxButton size="sm" @click="reload">重新加载</LxButton>
    </div>
    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: Role) => row.id"
      :rows="rows"
      :filtered="hasFilters"
      :empty-text="error ? '请重新加载角色列表' : hasFilters ? '暂无匹配的角色' : '暂无角色'"
      label="角色列表"
      density="compact"
      :sorts="sorts"
      scroll-memory-key="role"
      @sort-change="changeSort"
    >
      <template #tenant="{ row }">
        <div class="tenant">
          <span>{{ row.tenantName || '—' }}</span>
          <code>{{ row.tenantCode }}</code>
        </div>
      </template>
      <template #dataScope="{ row }">
        <span class="scope-tag">{{ scopeLabels[row.dataScope] ?? '未知范围' }}</span>
      </template>
      <template #status="{ row }"><LxStatusTag :status="row.status" /></template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton :disabled="locked" size="sm" variant="ghost" @click="openEditor(row)">
            {{ overview || !auth.hasPermission('system:role:update') ? '查看详情' : '编辑' }}
          </LxButton>
          <LxButton
            v-perm="'system:role:assign'"
            :disabled="locked"
            size="sm"
            variant="ghost"
            @click="assignTarget = row"
          >
            {{ overview ? '查看授权' : '资源授权' }}
          </LxButton>
          <LxButton
            v-if="!overview"
            v-perm="'system:role:delete'"
            :disabled="row.protectedRole || locked"
            :title="row.protectedRole ? '受保护角色不允许删除' : undefined"
            size="sm"
            variant="danger"
            @click="askDelete(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>
    <LxPagination
      v-model:page="pageNum"
      v-model:size="pageSize"
      :total="total"
      :disabled="busy"
      @change="reload"
    />

    <LxDialog
      :open="dialogOpen"
      :dismissible="!saving"
      :close-on-outside="false"
      :title="inspecting ? '角色详情' : editing ? '编辑角色' : '新建角色'"
      :description="
        editing?.tenantCode
          ? editing.tenantCode + ' / ' + editing.roleCode
          : '角色编码创建后不可修改。'
      "
      width="570px"
      @update:open="
        (value) => {
          if (!value) closeEditor();
        }
      "
    >
      <p v-if="detailLoading" role="status">正在加载角色数据范围…</p>
      <div v-else-if="detailError" class="page-error" role="alert">
        {{ detailError }}<LxButton size="sm" @click="openEditor(editing)">重试</LxButton>
      </div>
      <dl v-else-if="inspecting" class="role-details">
        <dt>所属租户</dt>
        <dd>{{ editing?.tenantName || auth.profile?.tenantCode }} {{ editing?.tenantCode }}</dd>
        <dt>角色编码</dt>
        <dd>{{ form.roleCode }}</dd>
        <dt>角色名称</dt>
        <dd>{{ form.roleName }}</dd>
        <dt>数据范围</dt>
        <dd>{{ scopeLabels[form.dataScope] }}</dd>
        <template v-if="form.dataScope === 'CUSTOM'">
          <dt>组织 ID</dt>
          <dd>{{ form.scopeOrganizationIds.join('、') || '未指定' }}</dd>
          <dt>部门 ID</dt>
          <dd>{{ form.scopeDepartmentIds.join('、') || '未指定' }}</dd>
        </template>
        <dt>受保护</dt>
        <dd>{{ editing?.protectedRole ? '是' : '否' }}</dd>
        <dt>状态</dt>
        <dd><LxStatusTag :status="form.status" /></dd>
      </dl>
      <form
        v-else
        id="role-form"
        :inert="saving"
        class="form-grid"
        novalidate
        @submit.prevent="save"
      >
        <div class="role-field">
          <label for="role-code">角色编码</label>
          <LxInput
            id="role-code"
            v-model="form.roleCode"
            :disabled="!!editing"
            :invalid="!!codeError"
            placeholder="如 ROLE_AUDITOR"
            :aria-describedby="codeError ? 'role-code-error' : undefined"
            @update:model-value="codeError = formError = ''"
          />
          <span v-if="codeError" id="role-code-error" class="field-error" role="alert">{{
            codeError
          }}</span>
        </div>
        <div class="role-field">
          <label for="role-name">角色名称</label>
          <LxInput
            id="role-name"
            v-model="form.roleName"
            :invalid="!!nameError"
            placeholder="请输入角色名称"
            :aria-describedby="nameError ? 'role-name-error' : undefined"
            @update:model-value="nameError = formError = ''"
          />
          <span v-if="nameError" id="role-name-error" class="field-error" role="alert">{{
            nameError
          }}</span>
        </div>
        <div class="role-field">
          <label for="role-scope">数据范围</label>
          <LxSelect
            id="role-scope"
            v-model="form.dataScope"
            :options="scopeOptions"
            label="数据范围"
            @update:model-value="formError = ''"
          />
        </div>
        <div v-if="editing" class="role-field">
          <label for="role-status">状态</label>
          <LxSelect
            id="role-status"
            v-model="form.status"
            :options="statuses"
            label="角色状态"
            @update:model-value="formError = ''"
          />
        </div>
        <p>数据范围仅作用于已授权的操作。主部门不包含兼职部门，全部范围不跨租户。</p>
        <RoleDataScopeFields
          v-if="form.dataScope === 'CUSTOM'"
          v-model:departments="form.scopeDepartmentIds"
          v-model:organizations="form.scopeOrganizationIds"
          @ready="scopeReady = $event"
        />
        <p v-if="scopeChanged" class="warning">
          修改数据范围或状态将使当前租户旧会话失效，需重新登录。
        </p>
        <div v-if="formError" class="page-error" role="alert">{{ formError }}</div>
      </form>
      <template #footer>
        <LxButton :disabled="saving" variant="ghost" @click="closeEditor">{{
          inspecting ? '关闭' : '取消'
        }}</LxButton>
        <LxButton
          v-if="!inspecting"
          :disabled="saveDisabled"
          :loading="saving"
          variant="primary"
          type="submit"
          form="role-form"
          >保存</LxButton
        >
      </template>
    </LxDialog>

    <RoleGrantDialog
      v-if="assignTarget"
      :key="assignTarget.id"
      :role="assignTarget"
      :read-only="overview"
      @close="assignTarget = null"
      @saved="finishAssignment"
    />
    <LxDialog
      :open="!!deleteTarget"
      title="删除角色"
      :dismissible="!deleting"
      @update:open="
        (value) => {
          if (!value && !deleting) deleteTarget = null;
        }
      "
    >
      <p>确认删除角色「{{ deleteTarget?.roleName }}」（{{ deleteTarget?.roleCode }}）？</p>
      <p class="warning">
        删除会清理关联的用户绑定和权限，当前租户用户需重新登录。此操作不可恢复。
      </p>
      <div v-if="deleteError" class="page-error" role="alert">{{ deleteError }}</div>
      <template #footer>
        <LxButton :disabled="deleting" variant="ghost" @click="deleteTarget = null">取消</LxButton>
        <LxButton :loading="deleting" variant="danger" @click="remove">确认删除</LxButton>
      </template>
    </LxDialog>
  </div>
</template>
<style lang="scss" scoped>
.role-page {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s4);
  min-width: 0;
  container-type: inline-size;
  :deep(.lx-data-table__table) {
    table-layout: fixed;
  }
  :deep(td),
  :deep(th) {
    padding: var(--c-s2) var(--c-s3);
    white-space: normal;
    overflow-wrap: anywhere;
  }
  :deep(.lx-data-table__state) {
    text-align: center;
  }
}
.tenant {
  display: grid;
  gap: var(--c-s1);
  min-width: 0;
  code {
    font: var(--c-text-sm) var(--c-font-mono);
    color: var(--c-ink-500);
  }
}
.scope-tag {
  display: inline-flex;
  padding: 2px 6px;
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}
.table-actions,
.page-error {
  display: flex;
  align-items: center;
  gap: var(--c-s1);
  flex-wrap: wrap;
}
.page-error,
.warning {
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
}
.page-error {
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  justify-content: space-between;
}
.warning {
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
}
.role-details {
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
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
  > p,
  > .page-error,
  > .scope-fields {
    grid-column: 1/-1;
    margin: 0;
  }
  > p:not(.warning) {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}
.role-field {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  align-content: start;
  gap: var(--c-s2);
  label,
  .field-error {
    font-size: var(--c-text-md);
  }
  .field-error {
    color: var(--c-danger-fg);
  }
}
@media (max-width: 620px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
@container (max-width:921px) {
  .role-page :deep(.lx-data-table__table) {
    display: block;
    min-width: 0 !important;
  }
  .role-page :deep(thead) {
    position: absolute;
    clip-path: inset(50%);
    width: 1px;
    height: 1px;
    overflow: hidden;
  }
  .role-page :deep(tbody) {
    display: block;
  }
  .role-page :deep(tbody tr) {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--c-s2);
    padding: var(--c-s3);
    border-bottom: 1px solid var(--c-line);
  }
  .role-page :deep(td) {
    border: 0;
    padding: 0;
    height: auto;
    min-width: 0;
  }
  .role-page :deep([data-column='roleCode']) {
    font: var(--c-text-sm) var(--c-font-mono);
    color: var(--c-ink-500);
  }
  .role-page :deep([data-column='roleName']) {
    order: -2;
    font-weight: 600;
  }
  .role-page :deep([data-column='tenant']) {
    flex-basis: 100%;
    order: -1;
  }
  .role-page :deep([data-column='protectedRole']) {
    font-size: var(--c-text-sm);
    color: var(--c-ink-600);
  }
  .role-page :deep([data-column='protectedRole']::before) {
    content: '受保护 ';
  }
  .role-page :deep([data-column='actions']) {
    margin-left: auto;
  }
  .tenant {
    display: flex;
    gap: var(--c-s2);
  }
}
@container (max-width:540px) {
  .role-page :deep(.lx-page-header) {
    gap: var(--c-s2);
  }
  .role-page :deep([data-column='roleCode']) {
    flex-basis: 100%;
  }
  .role-page :deep([data-column='actions']) {
    flex-basis: 100%;
  }
  .table-actions {
    justify-content: flex-end;
  }
}
</style>
