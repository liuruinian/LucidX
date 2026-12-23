<script lang="ts" setup>
import { nextTick, onBeforeUnmount, ref } from 'vue';
import { resetUserPassword } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { User } from '@/types/system';
import { passwordError, userError } from '../userValidation';

const props = defineProps<{ user: User }>();
const emit = defineEmits<{ close: []; saved: [] }>();
const first = ref('');
const repeat = ref('');
const firstError = ref('');
const repeatError = ref('');
const serverError = ref('');
const saving = ref(false);
const form = ref<HTMLFormElement>();
function clear() {
  first.value = '';
  repeat.value = '';
}
function close() {
  if (!saving.value) {
    clear();
    emit('close');
  }
}
function edited() {
  firstError.value = repeatError.value = serverError.value = '';
}
async function save() {
  if (saving.value) return;
  firstError.value = passwordError(first.value);
  repeatError.value = first.value === repeat.value ? '' : '两次输入的密码不一致，请重新确认。';
  if (firstError.value || repeatError.value) {
    await nextTick();
    form.value?.querySelector<HTMLInputElement>('[aria-invalid="true"]')?.focus();
    return;
  }
  saving.value = true;
  try {
    await resetUserPassword(props.user.id, first.value);
    clear();
    emit('saved');
  } catch (cause) {
    clear();
    serverError.value = userError(cause, '未确认重置结果，请核对后再操作。');
  } finally {
    saving.value = false;
  }
}
onBeforeUnmount(clear);
</script>
<template>
  <LxDialog
    :open="true"
    title="重置密码"
    :description="'目标账号 · ' + user.username + '  ' + (user.nickname ?? '')"
    :dismissible="!saving"
    :close-on-outside="false"
    width="450px"
    @update:open="
      (value) => {
        if (!value) close();
      }
    "
  >
    <form id="reset-user-password" ref="form" :inert="saving" novalidate @submit.prevent="save">
      <p v-if="serverError" role="alert">{{ serverError }}</p>
      <label
        >新密码
        <LxInput
          v-model="first"
          type="password"
          autocomplete="new-password"
          aria-label="新密码"
          :invalid="!!firstError"
          @update:model-value="edited"
        />
        <span v-if="firstError" role="alert">{{ firstError }}</span>
        <span v-else>8 至 64 个字符，最多 72 字节。</span>
      </label>
      <label
        >确认新密码
        <LxInput
          v-model="repeat"
          type="password"
          autocomplete="new-password"
          aria-label="确认新密码"
          :invalid="!!repeatError"
          @update:model-value="edited"
        />
        <span v-if="repeatError" role="alert">{{ repeatError }}</span>
      </label>
      <p>重置后旧密码将无法用于新登录，其他账号的密码不受影响。</p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="close">取消</LxButton>
      <LxButton :loading="saving" variant="primary" type="submit" form="reset-user-password"
        >确认重置</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped>
form,
label {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--c-s2);
}
form {
  gap: var(--c-s4);
}
label {
  font-size: var(--c-text-md);
}
span,
p {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  overflow-wrap: anywhere;
}
[role='alert'] {
  color: var(--c-danger-fg);
}
</style>
