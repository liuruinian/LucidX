<script lang="ts" setup>
import { onMounted, ref } from 'vue';
import {
  bindUserRoles,
  deleteUser,
  getUser,
  getUserPage,
  resetUserPassword,
  exportUsers,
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
import UserFormDialog from './components/UserFormDialog.vue';
import { useTable } from '@/composables/useTable';
import type { Role, User } from '@/types/system';
import UserMembershipDialog from './components/UserMembershipDialog.vue';
import UserOidcBindingDialog from './components/UserOidcBindingDialog.vue';

defineOptions({ name: 'UserView' });

const { rows, total, loading, error, pageNum, pageSize, load, applyFilters, changeSort } =
  useTable<User>({
    fetchData: getUserPage,
  });
const keyword = ref('');
const status = ref('');
const dialogOpen = ref(false);
const editingUser = ref<User>();
const exporting = ref(false);
const exportError = ref('');
const roleDialogOpen = ref(false);
const roleSaving = ref(false);
const roleError = ref('');
const roleUserId = ref<string | null>(null);
const selectedRoleIds = ref<string[]>([]);
const roles = ref<Role[]>([]);
const membershipOpen = ref(false);
const membershipUser = ref<User>();
const oidcOpen = ref(false);
const oidcUser = ref<User>();

const columns: LxColumn<User>[] = [
  { id: 'username', header: '用户名', key: 'username', width: 'medium' },
  { id: 'nickname', header: '昵称', key: 'nickname', width: 'medium' },
  {
    id: 'email',
    header: '邮箱',
    width: 'long',
    value: (row) =>
      row.fieldAccess?.email?.read && row.fieldAccess.email.read !== 'HIDDEN'
        ? (row.email ?? '未填写')
        : '无查看权限',
  },
  {
    id: 'mobile',
    header: '手机号',
    width: 'medium',
    value: (row) =>
      row.fieldAccess?.mobile?.read && row.fieldAccess.mobile.read !== 'HIDDEN'
        ? (row.mobile ?? '未填写')
        : '无查看权限',
  },
  {
    id: 'department',
    header: '主部门',
    width: 'medium',
    value: (row) => row.primaryDepartmentName ?? '未归属',
  },
  {
    id: 'posts',
    header: '岗位',
    width: 'long',
    value: (row) => row.postNames?.join('、') || '未绑定',
  },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'wide', slot: 'actions' },
];

function openMembership(row: User) {
  membershipUser.value = row;
  membershipOpen.value = true;
}

function openOidc(row: User) {
  oidcUser.value = row;
  oidcOpen.value = true;
}

function openCreate() {
  editingUser.value = undefined;
  dialogOpen.value = true;
}

function openEdit(row: User) {
  editingUser.value = row;
  dialogOpen.value = true;
}

async function exportVisibleUsers() {
  if (exporting.value) return;
  exporting.value = true;
  exportError.value = '';
  try {
    const blob = await exportUsers(keyword.value, status.value);
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'users.csv';
    link.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (cause) {
    exportError.value =
      cause instanceof Error ? cause.message : '用户导出失败，请检查导出权限后重试';
  } finally {
    exporting.value = false;
  }
}

async function openRoles(row: User) {
  roleError.value = '';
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
  if (!roleUserId.value || roleSaving.value) {
    return;
  }
  roleSaving.value = true;
  roleError.value = '';
  try {
    await bindUserRoles(roleUserId.value, selectedRoleIds.value);
    roleDialogOpen.value = false;
    // 绑定后租户会话版本变化，由 HTTP 层触发重新登录。其他加载错误由表格显示。
    await load().catch(() => undefined);
  } catch (cause) {
    roleError.value = cause instanceof Error ? cause.message : '角色绑定失败，请重试';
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
    <LxPageHeader
      subtitle="维护当前租户用户、组织归属、企业身份、角色绑定与密码。"
      title="用户管理"
    >
      <template #actions>
        <LxButton
          v-perm="'system:user:export'"
          :loading="exporting"
          variant="secondary"
          @click="exportVisibleUsers"
          >导出用户
        </LxButton>
        <LxButton v-perm="'system:user:create'" variant="primary" @click="openCreate"
          >新建用户
        </LxButton>
      </template>
    </LxPageHeader>

    <p v-if="exportError" class="page-error" role="alert">{{ exportError }}</p>
    <LxFilterBar
      :loading="loading"
      @reset="
        keyword = '';
        status = '';
        applyFilters({});
      "
      @search="applyFilters({ keyword, status })"
    >
      <LxInput v-model="keyword" aria-label="用户关键字" placeholder="用户名或昵称" />
      <LxSelect
        v-model="status"
        :options="[
          { value: '', label: '全部' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
        label="用户状态"
      />
    </LxFilterBar>

    <div v-if="error" class="page-error" role="alert">
      <span>用户列表加载失败，请重试。</span>
      <LxButton size="sm" variant="secondary" @click="load">重新加载</LxButton>
    </div>

    <LxDataTable
      :columns="columns"
      :loading="loading"
      :row-key="(row: User) => row.id"
      :rows="rows"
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
            >编辑
          </LxButton>
          <LxButton v-perm="'system:user:update'" size="sm" variant="ghost" @click="openRoles(row)"
            >角色
          </LxButton>
          <LxButton
            v-perm="'system:user:assign-membership'"
            size="sm"
            variant="ghost"
            @click="openMembership(row)"
            >组织归属
          </LxButton>
          <LxButton v-perm="'system:user:update'" size="sm" variant="ghost" @click="openOidc(row)"
            >企业身份
          </LxButton>
          <LxButton
            v-perm="'system:user:reset-password'"
            size="sm"
            variant="ghost"
            @click="resetPassword(row)"
            >重置密码
          </LxButton>
          <LxButton v-perm="'system:user:delete'" size="sm" variant="danger" @click="remove(row)"
            >删除
          </LxButton>
        </div>
      </template>
    </LxDataTable>
    <LxPagination v-model:page="pageNum" v-model:size="pageSize" :total="total" @change="load" />

    <UserFormDialog
      v-model:open="dialogOpen"
      :user="editingUser"
      @saved="load().catch(() => undefined)"
    />

    <UserMembershipDialog
      v-model:open="membershipOpen"
      :user="membershipUser"
      @saved="load().catch(() => undefined)"
    />

    <UserOidcBindingDialog
      v-model:open="oidcOpen"
      :user="oidcUser"
      @saved="load().catch(() => undefined)"
    />

    <LxDialog v-model:open="roleDialogOpen" title="绑定角色" width="520px">
      <p v-if="roleError" role="alert">{{ roleError }}</p>
      <div class="role-list">
        <label v-for="role in roles" :key="role.id" class="role-option">
          <input v-model="selectedRoleIds" :value="role.id" type="checkbox" />
          <span>{{ role.roleName }}（{{ role.roleCode }}）</span>
        </label>
        <p v-if="!roles.length" class="muted">当前租户暂无角色。</p>
      </div>
      <template #footer>
        <LxButton variant="ghost" @click="roleDialogOpen = false">取消</LxButton>
        <LxButton :loading="roleSaving" variant="primary" @click="saveRoles">保存</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style lang="scss" scoped>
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

.role-option {
  display: flex;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.role-list {
  display: grid;
  gap: var(--c-s2);
}

.muted {
  color: var(--c-ink-500);
}
</style>
