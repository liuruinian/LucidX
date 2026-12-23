<script setup lang="ts">
import { isAxiosError } from 'axios';
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { getPackage, deletePackage } from '@/api/package';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { ProductPackage } from '@/types/system';

const props = defineProps<{ target: ProductPackage }>();
const emit = defineEmits<{ close: []; deleted: [] }>();
const current = ref<Awaited<ReturnType<typeof getPackage>>>();
const code = ref('');
const loading = ref(true),
  saving = ref(false);
const error = ref('');
let request = 0;
const canDelete = computed(
  () =>
    !!current.value &&
    !error.value &&
    !loading.value &&
    !saving.value &&
    Number(current.value.tenantCount) === 0 &&
    current.value.packageCode === code.value,
);
async function inspect() {
  const seq = ++request;
  loading.value = true;
  error.value = '';
  current.value = undefined;
  code.value = '';
  try {
    const data = await getPackage(props.target.id);
    if (seq !== request) return;
    if (
      data.packageCode !== props.target.packageCode ||
      data.packageName !== props.target.packageName ||
      (props.target.revision && data.revision !== props.target.revision)
    ) {
      throw new Error('产品包已变化，请关闭并刷新列表。');
    }
    current.value = data;
  } catch (cause) {
    if (seq === request)
      error.value =
        cause instanceof Error && !isAxiosError(cause)
          ? cause.message
          : '绑定关系读取失败，请重试。';
  } finally {
    if (seq === request) loading.value = false;
  }
}
function close() {
  if (!saving.value) {
    request++;
    emit('close');
  }
}
async function remove() {
  if (!current.value || !canDelete.value) return;
  saving.value = true;
  try {
    await deletePackage(current.value.id, current.value.revision);
    emit('deleted');
  } catch (cause) {
    error.value =
      cause instanceof Error && !isAxiosError(cause)
        ? cause.message
        : '未确认删除结果，请重新核对。';
  } finally {
    saving.value = false;
  }
}
onMounted(inspect);
onBeforeUnmount(() => {
  request++;
});
</script>
<template>
  <LxDialog
    :open="true"
    :dismissible="!saving"
    :close-on-outside="false"
    title="删除产品包"
    :description="target.packageName + '（' + target.packageCode + '）'"
    @update:open="
      (value) => {
        if (!value) close();
      }
    "
  >
    <p v-if="loading" role="status">正在核对绑定关系…</p>
    <p v-else-if="error" role="alert">
      {{ error }} <LxButton size="sm" @click="inspect">重试</LxButton>
    </p>
    <p v-else-if="current && Number(current.tenantCount) > 0" role="alert">
      已绑定 {{ current.tenantCount }} 家企业，请先在租户管理中解除绑定。
    </p>
    <form v-else-if="current" id="delete-package" @submit.prevent="remove">
      <p>
        确认删除后将移除该产品包及其
        {{ current.totalResourceCount }} 项资源选择，无法恢复。系统资源本身会保留。
      </p>
      <label
        >输入产品包编码 <strong>{{ current.packageCode }}</strong> 确认删除
        <LxInput
          v-model="code"
          aria-label="确认产品包编码"
          autocomplete="off"
          :disabled="saving"
          spellcheck="false"
        />
      </label>
    </form>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="close">取消</LxButton>
      <LxButton
        variant="danger"
        type="submit"
        form="delete-package"
        :loading="saving"
        :disabled="!canDelete"
        >确认删除</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped>
p,
label {
  margin: 0;
  font-size: var(--c-text-md);
  overflow-wrap: anywhere;
  line-height: var(--c-lh-normal);
}
label {
  display: block;
  margin-top: var(--c-s4);
}
label :deep(.lx-input) {
  margin-top: var(--c-s2);
}
[role='alert'],
form p {
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
  padding: var(--c-s3);
  border-radius: var(--c-r-md);
}
</style>
