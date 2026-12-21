<script lang="ts" setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { createUser, getUser, getUserFieldPolicy, updateUser } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import type { User, UserCreateInput, UserFieldAccess } from '@/types/system';

const props = defineProps<{ user?: User }>();
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();
const loading = ref(false);
const saving = ref(false);
const ready = ref(false);
const error = ref('');
const metadata = ref<UserFieldAccess>({});
const currentValues = ref<Pick<User, 'email' | 'mobile'>>({});
const form = reactive({
  username: '',
  password: '',
  nickname: '',
  email: '',
  mobile: '',
  status: 'ACTIVE',
});
const dirty = reactive({ email: false, mobile: false });
const fields = ['email', 'mobile'] as const;
const editing = computed(() => !!props.user);
let request = 0;

async function load() {
  const seq = ++request;
  ready.value = false;
  if (!open.value) {
    loading.value = false;
    return;
  }
  loading.value = true;
  error.value = '';
  metadata.value = {};
  Object.assign(form, {
    username: '',
    password: '',
    nickname: '',
    email: '',
    mobile: '',
    status: 'ACTIVE',
  });
  Object.assign(dirty, { email: false, mobile: false });
  try {
    const user = props.user ? await getUser(props.user.id) : undefined;
    const policy = user ? (user.fieldAccess ?? {}) : await getUserFieldPolicy('system:user:create');
    if (seq !== request) return;
    metadata.value = policy;
    currentValues.value = { email: user?.email, mobile: user?.mobile };
    Object.assign(form, {
      username: user?.username ?? '',
      nickname: user?.nickname ?? '',
      status: user?.status ?? 'ACTIVE',
    });
    for (const field of fields)
      form[field] = policy[field]?.read === 'RAW' ? (user?.[field] ?? '') : '';
    ready.value = true;
  } catch (cause) {
    if (seq === request)
      error.value = cause instanceof Error ? cause.message : '用户与字段权限加载失败，请重试';
  } finally {
    if (seq === request) loading.value = false;
  }
}

watch([open, () => props.user?.id], load);
onBeforeUnmount(() => {
  request++;
});

function visible(field: 'email' | 'mobile') {
  return (
    metadata.value[field]?.writable ||
    ['RAW', 'MASKED'].includes(metadata.value[field]?.read ?? 'HIDDEN')
  );
}

async function save() {
  if (saving.value || loading.value || !ready.value) return;
  error.value = '';
  if (form.nickname.length > 64) {
    error.value = '昵称不得超过 64 字符';
    return;
  }
  if (
    !editing.value &&
    (!/^[A-Za-z0-9][A-Za-z0-9_.@-]{2,63}$/.test(form.username) ||
      form.password.length < 8 ||
      form.password.length > 64)
  ) {
    error.value = '用户名需为 3 至 64 位有效字符，密码需为 8 至 64 位';
    return;
  }
  const sensitive: Pick<UserCreateInput, 'email' | 'mobile'> = {};
  for (const field of fields) {
    if (metadata.value[field]?.writable && dirty[field])
      sensitive[field] = form[field].trim() || null;
  }
  saving.value = true;
  try {
    if (props.user)
      await updateUser({
        id: props.user.id,
        nickname: form.nickname,
        status: form.status,
        ...sensitive,
      });
    else
      await createUser({
        username: form.username,
        password: form.password,
        nickname: form.nickname,
        ...sensitive,
      });
    open.value = false;
    emit('saved');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '用户保存失败，请重试';
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="false"
    :dismissible="!saving"
    :title="editing ? '编辑用户' : '新建用户'"
    width="620px"
  >
    <div v-if="error" class="form-error" role="alert">
      {{ error }}
      <LxButton v-if="!ready" size="sm" @click="load">重试</LxButton>
    </div>
    <LxEmptyState v-if="loading" mode="loading" />
    <form v-else-if="ready" class="form-grid" @submit.prevent="save">
      <label
        >用户名
        <LxInput v-model="form.username" :disabled="editing" />
      </label>
      <label v-if="!editing"
        >密码
        <LxInput v-model="form.password" aria-label="密码" type="password" />
      </label>
      <label
        >昵称
        <LxInput v-model="form.nickname" />
      </label>
      <template v-for="field in fields" :key="field">
        <label v-if="visible(field)"
          >{{ field === 'email' ? '邮箱' : '手机号' }}
          <LxInput
            :aria-label="field === 'email' ? '邮箱' : '手机号'"
            :disabled="!metadata[field]?.writable"
            :model-value="metadata[field]?.writable ? form[field] : (currentValues[field] ?? '')"
            :placeholder="metadata[field]?.read === 'RAW' ? '' : '不可查看原文，可填写新值'"
            :type="field === 'email' && metadata[field]?.writable ? 'email' : 'text'"
            @update:model-value="
              form[field] = $event;
              dirty[field] = true;
            "
          />
          <span v-if="metadata[field]?.read === 'MASKED'" class="field-note"
            >当前值已脱敏：{{ currentValues[field] ?? '未填写' }}</span
          >
          <span v-if="!metadata[field]?.writable" class="field-note"
            >无字段修改权限，不会回传该字段</span
          >
        </label>
      </template>
      <label v-if="editing"
        >状态
        <LxSelect
          v-model="form.status"
          :options="[
            { value: 'ACTIVE', label: '启用' },
            { value: 'DISABLED', label: '停用' },
          ]"
          label="用户状态"
        />
      </label>
      <p class="field-note form-note">
        邮箱与手机号由独立字段权限控制。不可见字段不展示；未修改或无权修改的字段不会提交，原值保留。
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消 </LxButton>
      <LxButton :disabled="loading || !ready" :loading="saving" variant="primary" @click="save"
        >保存
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
}

.form-grid label {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
  min-width: 0;
}

.field-note {
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  overflow-wrap: anywhere;
}

.form-note {
  grid-column: 1 / -1;
  margin: 0;
  line-height: var(--c-lh-normal);
}

.form-error {
  display: flex;
  flex-wrap: wrap;
  gap: var(--c-s2);
  padding: var(--c-s3);
  color: var(--c-danger-fg);
  background: var(--c-danger-bg);
  border-radius: var(--c-r-sm);
}

@media (max-width: 767px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
