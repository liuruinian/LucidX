<script lang="ts" setup>
import { computed, reactive, ref, watch } from 'vue';
import {
  createDepartment,
  createOrganization,
  createPost,
  getDepartmentTree,
  updateDepartment,
  updateOrganization,
  updatePost,
} from '@/api/organization';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import type { Department, Organization } from '@/types/organization';
import { type DirectoryKind, directoryLabels, type DirectoryRow } from '../organizationModel';
import { parentOptions } from '../organizationTree';

const props = defineProps<{
  kind: DirectoryKind;
  row?: DirectoryRow;
  organizations: Organization[];
  organizationId?: string;
}>();
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();
const label = computed(() => directoryLabels[props.kind]);
const saving = ref(false);
const error = ref('');
const parentLoading = ref(false);
const parents = ref<Department[]>([]);
let parentRequest = 0;
const form = reactive({
  code: '',
  name: '',
  organizationId: '',
  parentId: '0',
  sortNo: 0 as number | null | undefined,
  status: 'ACTIVE',
});
const organizationOptions = computed(() =>
  props.organizations.map((value) => ({
    value: value.id,
    label: value.organizationName,
    disabled: value.status !== 'ACTIVE' && value.id !== props.row?.organizationId,
  })),
);

watch(
  open,
  (value) => {
    if (!value) return;
    error.value = '';
    Object.assign(form, {
      code: props.row?.code ?? '',
      name: props.row?.name ?? '',
      organizationId:
        props.row?.organizationId ??
        (props.organizationId ||
          props.organizations.find((value) => value.status === 'ACTIVE')?.id ||
          ''),
      parentId: props.row?.parentId ?? '0',
      sortNo: props.row?.sortNo ?? 0,
      status: props.row?.status ?? 'ACTIVE',
    });
  },
  { flush: 'sync' },
);
watch([open, () => form.organizationId], async ([value, id]) => {
  const current = ++parentRequest;
  if (!value || props.kind !== 'department' || !id) {
    parents.value = [];
    parentLoading.value = false;
    return;
  }
  parentLoading.value = true;
  try {
    const result = await getDepartmentTree(id);
    if (current === parentRequest) parents.value = result;
  } catch (cause) {
    if (current === parentRequest)
      error.value = cause instanceof Error ? cause.message : '上级部门加载失败，请重试';
  } finally {
    if (current === parentRequest) parentLoading.value = false;
  }
});

async function save() {
  if (saving.value || parentLoading.value) return;
  error.value = '';
  if (!form.name.trim() || form.name.trim().length > 128) {
    error.value = '名称不能为空且不超过 128 字符';
    return;
  }
  if (!props.row && !/^[A-Za-z][A-Za-z0-9_-]{1,63}$/.test(form.code.trim())) {
    error.value = '编码须以字母开头，长度 2~64，仅含字母、数字、下划线或中划线';
    return;
  }
  if (props.kind !== 'organization' && !form.organizationId) {
    error.value = '请选择所属组织';
    return;
  }
  if (form.sortNo == null || !Number.isInteger(form.sortNo) || form.sortNo < 0) {
    error.value = '排序须为非负整数';
    return;
  }
  saving.value = true;
  try {
    const name = form.name.trim();
    const code = form.code.trim();
    const sortNo = form.sortNo;
    if (props.kind === 'organization') {
      if (props.row)
        await updateOrganization({
          id: props.row.id,
          expectedRevision: props.row.revision,
          organizationName: name,
          sortNo,
          status: form.status,
        });
      else await createOrganization({ organizationCode: code, organizationName: name, sortNo });
    } else if (props.kind === 'department') {
      if (props.row)
        await updateDepartment({
          id: props.row.id,
          expectedRevision: props.row.revision,
          parentId: form.parentId,
          departmentName: name,
          sortNo,
          status: form.status,
        });
      else
        await createDepartment({
          organizationId: form.organizationId,
          parentId: form.parentId,
          departmentCode: code,
          departmentName: name,
          sortNo,
        });
    } else {
      if (props.row)
        await updatePost({
          id: props.row.id,
          expectedRevision: props.row.revision,
          postName: name,
          sortNo,
          status: form.status,
        });
      else
        await createPost({
          organizationId: form.organizationId,
          postCode: code,
          postName: name,
          sortNo,
        });
    }
    open.value = false;
    emit('saved');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '保存失败，请重试';
  } finally {
    saving.value = false;
  }
}

defineOptions({ name: 'OrganizationUnitForm' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="false"
    :dismissible="!saving"
    :title="`${row ? '编辑' : '新建'}${label}`"
    width="620px"
  >
    <form class="directory-form" @submit.prevent="save">
      <div v-if="error" class="directory-form__error" role="alert">{{ error }}</div>
      <label v-if="kind !== 'organization'"
        >所属组织
        <LxSelect
          v-model="form.organizationId"
          :disabled="!!row"
          :options="organizationOptions"
          filterable
          label="所属组织"
        />
      </label>
      <label
        >{{ label }}编码
        <LxInput
          v-model="form.code"
          :aria-label="`${label}编码`"
          :disabled="!!row"
          maxlength="64"
        />
      </label>
      <label
        >{{ label }}名称
        <LxInput v-model="form.name" :aria-label="`${label}名称`" maxlength="128" />
      </label>
      <label v-if="kind === 'department'"
        >上级部门
        <LxSelect
          v-model="form.parentId"
          :disabled="parentLoading"
          :options="parentOptions(parents, row?.id)"
          filterable
          label="上级部门"
        />
      </label>
      <label
        >排序
        <LxInputNumber v-model="form.sortNo" :max="2147483647" :min="0" aria-label="排序" />
      </label>
      <label v-if="row"
        >状态
        <LxSelect
          v-model="form.status"
          :options="[
            { value: 'ACTIVE', label: '启用' },
            { value: 'DISABLED', label: '停用' },
          ]"
          label="状态"
        />
      </label>
      <p class="directory-form__hint">
        编码{{
          kind !== 'organization' ? '与所属组织' : ''
        }}创建后不可修改。层级或状态变化会更新会话版本，可能需要重新登录。
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :disabled="parentLoading" :loading="saving" variant="primary" @click="save"
        >保存
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.directory-form {
  display: grid;
  gap: var(--c-s4);
}

.directory-form label {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
}

.directory-form__error {
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  overflow-wrap: anywhere;
}

.directory-form__hint {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  line-height: var(--c-lh-normal);
}
</style>
