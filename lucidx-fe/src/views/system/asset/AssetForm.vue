<!-- lucidx-codegen:v1 system:asset -->
<script lang="ts" setup>
import { ref } from 'vue';
import { createAsset, updateAsset } from '@/api/asset';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import type { Asset } from '@/types/asset';
import { draft, validate } from './form';

defineOptions({ name: 'AssetForm' });
const props = defineProps<{ row?: Asset }>();
const emit = defineEmits<{ saved: [] }>();
const open = defineModel<boolean>('open', { required: true });
const form = ref(draft(props.row));
const saving = ref(false);
const error = ref('');

async function save() {
  if (saving.value) {
    return;
  }
  error.value = validate(form.value);
  if (error.value) {
    return;
  }

  saving.value = true;
  try {
    if (props.row) {
      await updateAsset(props.row.id, form.value);
    } else {
      await createAsset(form.value);
    }
    open.value = false;
    emit('saved');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '保存失败，请重试';
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <LxDialog
    v-model:open="open"
    :dismissible="!saving"
    description="保存后将在当前租户内生效。"
    :title="row ? '编辑资产' : '新建资产'"
  >
    <form class="editor" @submit.prevent="save">
      <p v-if="error" role="alert">{{ error }}</p>
      <label>
        <span>资产编号</span>
        <LxInput v-model="form.code" aria-label="资产编号" maxlength="64" />
      </label>
      <label>
        <span>资产名称</span>
        <LxInput v-model="form.name" aria-label="资产名称" maxlength="128" />
      </label>
      <label>
        <span>数量</span>
        <LxInputNumber
          v-model="form.quantity"
          :max="2147483647"
          :min="-2147483648"
          aria-label="数量"
        />
      </label>
      <label>
        <span>启用</span>
        <LxSwitch v-model="form.enabled" label="启用" />
      </label>
      <label v-perm="'system:asset:field:email:write'">
        <span>联系邮箱</span>
        <LxInput
          aria-label="联系邮箱"
          maxlength="160"
          :model-value="form.email ?? ''"
          placeholder="填写新值，未修改时保留原值"
          @update:model-value="form.email = $event || null"
        />
      </label>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :loading="saving" variant="primary" @click="save">保存</LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.editor {
  display: grid;
  gap: var(--c-s4);

  label {
    display: grid;
    gap: var(--c-s2);
    color: var(--c-ink-700);
  }

  [role='alert'] {
    color: var(--c-danger-fg);
  }
}
</style>
