<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { createResource, deleteResource, getResourceTree, updateResource } from '@/api/resource';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import { LxDataTable, type LxColumn } from '@/components/data';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import type { Resource } from '@/types/system';

defineOptions({ name: 'ResourceView' });

interface ResourceRow extends Resource {
  depth: number;
  displayName: string;
}

const resourceTree = ref<Resource[]>([]);
const loading = ref(false);
const keyword = ref('');
const typeFilter = ref('');
const statusFilter = ref('');
const dialogOpen = ref(false);
const saving = ref(false);
const editingId = ref<string | null>(null);

function emptyForm() {
  return {
    parentId: '0',
    resourceType: 'MENU' as Resource['resourceType'],
    scope: 'T' as Resource['scope'],
    resourceCode: '',
    resourceName: '',
    perms: '',
    routePath: '',
    component: '',
    icon: '',
    sortNo: 0,
    visible: true,
    httpMethod: '',
    apiPattern: '',
    status: 'ACTIVE',
  };
}

const form = reactive(emptyForm());

function flatten(nodes: Resource[], depth = 0): ResourceRow[] {
  return nodes.flatMap((node) => [
    { ...node, depth, displayName: `${'　'.repeat(depth)}${node.resourceName}` },
    ...flatten(node.children ?? [], depth + 1),
  ]);
}

const tableRows = computed(() => {
  const query = keyword.value.trim().toLowerCase();
  return flatten(resourceTree.value).filter((row) => {
    const matchesKeyword =
      !query ||
      row.resourceName.toLowerCase().includes(query) ||
      row.resourceCode.toLowerCase().includes(query) ||
      (row.perms ?? '').toLowerCase().includes(query);
    const matchesType = !typeFilter.value || row.resourceType === typeFilter.value;
    const matchesStatus = !statusFilter.value || row.status === statusFilter.value;
    return matchesKeyword && matchesType && matchesStatus;
  });
});
const parentOptions = computed(() => [
  { value: '0', label: '根节点' },
  ...flatten(resourceTree.value).map((row) => ({ value: row.id, label: row.displayName })),
]);

const columns: LxColumn<ResourceRow>[] = [
  { id: 'resourceName', header: '资源名称', key: 'displayName', width: 'long', slot: 'name' },
  { id: 'resourceCode', header: '资源编码', key: 'resourceCode', width: 'long', mono: true },
  { id: 'resourceType', header: '类型', key: 'resourceType', width: 'short', slot: 'type' },
  { id: 'scope', header: '范围', key: 'scope', width: 'short', slot: 'scope' },
  { id: 'perms', header: '权限标识', key: 'perms', width: 'long', mono: true },
  { id: 'routePath', header: '路由', key: 'routePath', width: 'medium', mono: true },
  { id: 'status', header: '状态', key: 'status', width: 'short', slot: 'status' },
  { id: 'actions', header: '操作', width: 'medium', slot: 'actions' },
];

const typeLabels: Record<Resource['resourceType'], string> = {
  DIR: '目录',
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
};

const scopeLabels: Record<Resource['scope'], string> = {
  T: '租户',
  P: '平台',
};

async function load() {
  loading.value = true;
  try {
    resourceTree.value = await getResourceTree();
  } finally {
    loading.value = false;
  }
}

function openCreate(parentId = '0') {
  editingId.value = null;
  Object.assign(form, emptyForm(), { parentId });
  dialogOpen.value = true;
}

function openEdit(row: ResourceRow) {
  editingId.value = row.id;
  Object.assign(form, {
    parentId: row.parentId ?? '0',
    resourceType: row.resourceType,
    scope: row.scope,
    resourceCode: row.resourceCode,
    resourceName: row.resourceName,
    perms: row.perms ?? '',
    routePath: row.routePath ?? '',
    component: row.component ?? '',
    icon: row.icon ?? '',
    sortNo: row.sortNo ?? 0,
    visible: row.visible ?? true,
    httpMethod: row.httpMethod ?? '',
    apiPattern: row.apiPattern ?? '',
    status: row.status,
  });
  dialogOpen.value = true;
}

async function save() {
  saving.value = true;
  try {
    if (editingId.value) {
      await updateResource({
        id: editingId.value,
        resourceName: form.resourceName,
        perms: form.perms || undefined,
        routePath: form.routePath || undefined,
        component: form.component || undefined,
        icon: form.icon || undefined,
        sortNo: form.sortNo,
        visible: form.visible,
        httpMethod: form.httpMethod || undefined,
        apiPattern: form.apiPattern || undefined,
        status: form.status,
      });
    } else {
      await createResource({
        parentId: form.parentId,
        resourceType: form.resourceType,
        scope: form.scope,
        resourceCode: form.resourceCode,
        resourceName: form.resourceName,
        perms: form.perms || undefined,
        routePath: form.routePath || undefined,
        component: form.component || undefined,
        icon: form.icon || undefined,
        sortNo: form.sortNo,
        visible: form.visible,
        httpMethod: form.httpMethod || undefined,
        apiPattern: form.apiPattern || undefined,
      });
    }
    dialogOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

async function remove(row: ResourceRow) {
  if (!window.confirm(`确认删除资源「${row.resourceName}」？`)) return;
  await deleteResource(row.id);
  await load();
}

onMounted(load);
</script>

<template>
  <div class="resource-page">
    <LxPageHeader title="资源管理" subtitle="维护菜单、按钮与 API 权限资源树。">
      <template #actions>
        <LxButton v-perm="'system:resource:create'" variant="primary" @click="openCreate()"
          >新建资源</LxButton
        >
      </template>
    </LxPageHeader>

    <div class="resource-toolbar">
      <LxInput
        v-model="keyword"
        placeholder="搜索资源名称、编码或权限标识"
        aria-label="搜索资源"
        clearable
      />
      <LxSelect
        v-model="typeFilter"
        label="资源类型"
        :options="[
          { value: '', label: '全部类型' },
          { value: 'DIR', label: '目录' },
          { value: 'MENU', label: '菜单' },
          { value: 'BUTTON', label: '按钮' },
          { value: 'API', label: '接口' },
        ]"
      />
      <LxSelect
        v-model="statusFilter"
        label="资源状态"
        :options="[
          { value: '', label: '全部状态' },
          { value: 'ACTIVE', label: '启用' },
          { value: 'DISABLED', label: '停用' },
        ]"
      />
      <span class="resource-toolbar__count">共 {{ tableRows.length }} 条资源</span>
    </div>

    <LxDataTable
      :rows="tableRows"
      :columns="columns"
      :row-key="(row: ResourceRow) => row.id"
      :loading="loading"
      label="资源树"
    >
      <template #name="{ row }">
        <span class="resource-name" :style="{ paddingLeft: `${row.depth * 20}px` }">
          <LxIcon
            :name="
              row.resourceType === 'DIR'
                ? 'layers'
                : row.resourceType === 'MENU'
                  ? 'grid'
                  : row.resourceType === 'BUTTON'
                    ? 'key'
                    : 'link'
            "
            :size="15"
          />
          <span>{{ row.resourceName }}</span>
        </span>
      </template>
      <template #type="{ row }">
        <span class="type-tag">{{ typeLabels[row.resourceType] }}</span>
      </template>
      <template #scope="{ row }">
        <span class="scope-text">{{ scopeLabels[row.scope] }}</span>
      </template>
      <template #status="{ row }">
        <span class="status-tag" :data-status="row.status">
          <i aria-hidden="true" />
          {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
        </span>
      </template>
      <template #actions="{ row }">
        <div class="table-actions">
          <LxButton
            v-perm="'system:resource:create'"
            size="sm"
            variant="ghost"
            @click="openCreate(row.id)"
            >子资源</LxButton
          >
          <LxButton
            v-perm="'system:resource:update'"
            size="sm"
            variant="ghost"
            @click="openEdit(row)"
            >编辑</LxButton
          >
          <LxButton
            v-perm="'system:resource:delete'"
            size="sm"
            variant="danger"
            @click="remove(row)"
            >删除</LxButton
          >
        </div>
      </template>
    </LxDataTable>

    <LxDialog v-model:open="dialogOpen" :title="editingId ? '编辑资源' : '新建资源'" width="760px">
      <form class="form-grid" @submit.prevent="save">
        <label
          >父节点<LxSelect
            v-model="form.parentId"
            label="父节点"
            :options="parentOptions"
            :disabled="!!editingId"
        /></label>
        <label
          >资源类型<LxSelect
            v-model="form.resourceType"
            label="资源类型"
            :options="[
              { value: 'DIR', label: 'DIR' },
              { value: 'MENU', label: 'MENU' },
              { value: 'BUTTON', label: 'BUTTON' },
              { value: 'API', label: 'API' },
            ]"
            :disabled="!!editingId"
        /></label>
        <label
          >资源范围<LxSelect
            v-model="form.scope"
            label="资源范围"
            :options="[
              { value: 'T', label: 'T 租户可用' },
              { value: 'P', label: 'P 平台专属' },
            ]"
            :disabled="!!editingId"
        /></label>
        <label>资源编码<LxInput v-model="form.resourceCode" :disabled="!!editingId" /></label>
        <label>资源名称<LxInput v-model="form.resourceName" /></label>
        <label>权限标识<LxInput v-model="form.perms" /></label>
        <label>路由路径<LxInput v-model="form.routePath" /></label>
        <label>组件路径<LxInput v-model="form.component" /></label>
        <label>图标<LxInput v-model="form.icon" /></label>
        <label>排序<LxInputNumber v-model="form.sortNo" /></label>
        <label
          >HTTP 方法<LxInput v-model="form.httpMethod" placeholder="GET / POST / PUT / DELETE"
        /></label>
        <label
          >API 模式<LxInput v-model="form.apiPattern" placeholder="GET /system/user/{id}"
        /></label>
        <label v-if="editingId"
          >状态<LxSelect
            v-model="form.status"
            label="资源状态"
            :options="[
              { value: 'ACTIVE', label: '启用' },
              { value: 'DISABLED', label: '停用' },
            ]"
        /></label>
        <div class="switch-field">
          <span>可见</span><LxSwitch v-model="form.visible" label="资源可见" />
        </div>
      </form>
      <template #footer>
        <LxButton variant="ghost" @click="dialogOpen = false">取消</LxButton>
        <LxButton variant="primary" :loading="saving" @click="save">保存</LxButton>
      </template>
    </LxDialog>
  </div>
</template>

<style scoped lang="scss">
.resource-page {
  display: grid;
  gap: var(--c-s4);
}

.resource-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s3);

  :deep(.lx-input) {
    width: min(360px, 100%);
  }

  :deep(.lx-select-trigger) {
    width: 148px;
  }

  &__count {
    margin-left: auto;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    font-variant-numeric: tabular-nums;
  }
}

.resource-name {
  display: inline-flex;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-900);
  font-weight: 500;

  svg {
    color: var(--c-ink-400);
  }
}

.type-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  border-radius: 4px;
  background: var(--c-sunken);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.scope-text {
  color: var(--c-ink-600);
  font-size: var(--c-text-md);
}

.status-tag {
  display: inline-flex;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  gap: 5px;
  border-radius: 4px;
  background: var(--c-success-bg);
  color: var(--c-success-fg);
  font-size: var(--c-text-sm);
  font-weight: 500;

  i {
    width: 5px;
    height: 5px;
    border-radius: 50%;
    background: currentColor;
  }

  &[data-status='DISABLED'] {
    background: var(--c-sunken);
    color: var(--c-ink-500);
  }
}

.table-actions {
  display: flex;
  gap: 2px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.form-grid label,
.switch-field {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.switch-field {
  display: flex;
  align-items: center;
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
