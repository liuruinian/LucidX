<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import {
  bindUserRoles,
  createUser,
  deleteUser,
  getUser,
  getUserPage,
  resetUserPassword,
  updateUser,
} from '@/api/user';
import { getRolePage } from '@/api/role';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxFilterBar from '@/components/data/LxFilterBar.vue';
import LxPagination from '@/components/data/LxPagination.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import { useTable } from '@/composables/useTable';
import type { Role, User } from '@/types/system';

defineOptions({ name: 'UserView' });

const { rows, total, loading, error, pageNum, pageSize, load, applyFilters, changeSort } = useTable<User>({
  fetchData: getUserPage,
});
const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);
const roleDialogOpen = ref(false);
const roleSaving = ref(false);
const roleUserId = ref<string | null>(null);
const selectedRoleIds = ref<string[]>([]);
const roles = ref<Role[]>([]);

function emptyForm() {
  return {
    username: '',
    password: '',
    nickname: '',
    email: '',
    mobile: '',
    status: 'ACTIVE',
  };
}

const form = reactive(emptyForm());

const columns: LxColumn<User>[] = [
  { id: 'username', header: '用户名', key: 'username', width: 'medium' },
  { id: 'nickname', header: '昵称', key: 'nickname', width: 'medium' },
  { id: 'email', header: '邮箱', key: 'email', width: 'long' },
  { id: 'mobile', header: '手机号', key: 'mobile', width: 'medium' },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function openCreate() {
  editingId.value = null;
  Object.assign(form, emptyForm());
  dialogOpen.value = true;
}

function openEdit(row: User) {
  editingId.value = row.id;
  Object.assign(form, {
    username: row.username,
    password: '',
    nickname: row.nickname ?? '',
    email: row.email ?? '',
    mobile: row.mobile ?? '',
    status: row.status,
  });
  dialogOpen.value = true;
}

async function save() {
  saving.value = true;
  try {
    if (editingId.value) {
      await updateUser({
        id: editingId.value,
        nickname: form.nickname,
        email: form.email,
        mobile: form.mobile,
        status: form.status,
      });
    } else {
      await createUser({
        username: form.username,
        password: form.password,
        nickname: form.nickname,
        email: form.email,
        mobile: form.mobile,
      });
    }
    dialogOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

async function openRoles(row: User) {
  roleUserId.value = row.id;
  const [detail, rolePage] = await Promise.all([
    getUser(row.id),
    getRolePage({ pageNum: 1, pageSize: 100, filters: {} }),
  ]);
  roles.value = rolePage.records;
  selectedRoleIds.value = detail.roleIds ?? [];
  roleDialogOpen.value = true;
}

async function saveRoles() {
  if (!roleUserId.value) return;
  roleSaving.value = true;
  try {
    await bindUserRoles(roleUserId.value, selectedRoleIds.value);
    roleDialogOpen.value = false;
    await load();
  } finally {
    roleSaving.value = false;
  }
}

async function resetPassword(row: User) {
  const password = window.prompt('请输入新密码（8~64 位）');
  if (!password) return;
  await resetUserPassword(row.id, password);
}

async function remove(row: User) {
  if (!window.confirm(`确认删除用户「${row.username}」？`)) return;
  await deleteUser(row.id);
  await load();
}

onMounted(() => {
  void load().catch(() => undefined);
});
</script>

<template>
  <div class="user-page">
    <LxPageHeader title="用户管理" subtitle="维护当前租户用户、角色绑定与密码。">
      <template #actions>
        <LxButton v-perm="'system:user:create'" variant="primary" @click="openCreate"
          >新建用户</LxButton
        >
      </template>
    </LxPageHeader>

    <LxFilterBar
      :loading="loading"
      @search="applyFilters({ keyword, status })"
      @reset="
        keyword = '';
        status = '';
        applyFilters({});
      "
    >
      <LxInput v-model="keyword" placeholder="用户名或昵称" aria-label="用户关键字" />
      <LxSelect
        v-model="status"
        label="用户状态"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>用户列表加载失败，请重试。</span>
      <LxButton size="sm" variant="secondary" @click="load">重新加载</LxButton>
    </div>

    <LxDataTable
      :rows="rows"
      :columns="columns"
      :row-key="(row: User) => row.id"
      :loading="loading"
      density="compact"
      label="用户列表"
      @sort-change="changeSort"
    >
      <template #status="{ row }">
        <LxStatusTag :status="row.status" />
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton v-perm="'system:user:update'" size="sm" variant="ghost" @click="openEdit(row)"
            >编辑</LxButton
          >
          <LxButton v-perm="'system:user:update'" size="sm" variant="ghost" @click="openRoles(row)"
            >角色</LxButton
          >
          <LxButton
            v-perm="'system:user:reset-password'"
            size="sm"
            variant="ghost"
            @click="resetPassword(row)"
            >重置密码</LxButton
          >
          <LxButton v-perm="'system:user:delete'" size="sm" variant="danger" @click="remove(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <LxDialog v-model:open="dialogOpen" :title="editingId ? '编辑用户' : '新建用户'" width="620px">
      <form class="form-grid" @submit.prevent="save">
        <label>用户名<LxInput v-model="form.username" :disabled="!!editingId" /></label>
        <label v-if="!editingId">密码<LxInput v-model="form.password" type="password" /></label>
        <label>昵称<LxInput v-model="form.nickname" /></label>
        <label>邮箱<LxInput v-model="form.email" type="email" /></label>
        <label>手机号<LxInput v-model="form.mobile" /></label>
        <label v-if="editingId"
          >状态<LxSelect
            v-model="form.status"
            label="用户状态"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
        /></label>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="saving" @click="save">保存</LxButton>
      </template>
    </LxDialog>

    <LxDialog v-model:open="roleDialogOpen" title="绑定角色" width="520px">
      <div class="role-list">
        <label v-for="role in roles" :key="role.id" class="role-option">
          <input v-model="selectedRoleIds" type="checkbox" :value="role.id" />
          <span>{{ role.roleName }}（{{ role.roleCode }}）</span>
        </label>
        <p v-if="!roles.length" class="muted">当前租户暂无角色。</p>
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="roleDialogOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="roleSaving" @click="saveRoles">保存</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.user-page {
  display: grid;
  gap: var(--c-s4);
}

.table-actions {
  display: flex;
  gap: var(--c-s1);
}

.page-error {
  display: flex;
  padding: var(--c-s3) var(--c-s4);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid color-mix(in srgb, var(--c-danger-fg) 30%, var(--c-line));
  border-radius: var(--c-r-md);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-md);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.form-grid label,
.role-option {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.form-grid label {
  display: grid;
}

.role-list {
  display: grid;
  gap: var(--c-s2);
}

.muted {
  color: var(--c-ink-500);
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
