<script lang="ts" setup>
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { createUser, getUser, getUserFieldPolicy, updateUser } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import type { User, UserCreateInput, UserFieldAccess } from '@/types/system';
import { passwordError, userError } from '../userValidation';

const props = withDefaults(defineProps<{ user?: User; self?: boolean }>(), {
  user: undefined,
  self: false,
});
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [createdUsername?: string] }>();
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
const clearField = reactive({ email: false, mobile: false });
const formElement = ref<HTMLFormElement>();
const errors = ref<Partial<Record<keyof typeof form, string>>>({});
const serverAlert = ref<HTMLElement>();
const fields = ['email', 'mobile'] as const;
const editing = computed(() => !!props.user);
let request = 0;

async function load() {
  const seq = ++request;
  ready.value = false;
  form.password = '';
  currentValues.value = {};
  errors.value = {};
  error.value = '';
  Object.assign(clearField, { email: false, mobile: false });
  metadata.value = {};
  form.email = form.mobile = '';
  if (!open.value) {
    loading.value = false;
    return;
  }
  loading.value = true;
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
    const target = props.user;
    const user = target ? await getUser(target.id) : undefined;
    if (target && user?.id !== target.id) throw new Error('用户详情不匹配，请重新加载');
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
    if (seq === request) error.value = userError(cause, '用户与字段权限加载失败，请重试');
  } finally {
    if (seq === request) loading.value = false;
  }
}

watch([open, () => props.user?.id], load, { immediate: true });
watch(
  error,
  (value) => {
    if (value) serverAlert.value?.focus();
  },
  { flush: 'post' },
);
onBeforeUnmount(() => {
  request++;
  form.password = '';
});

function visible(field: 'email' | 'mobile') {
  return (
    metadata.value[field]?.writable ||
    ['RAW', 'MASKED'].includes(metadata.value[field]?.read ?? 'HIDDEN')
  );
}

function changed(field: keyof typeof form) {
  delete errors.value[field];
  error.value = '';
}

async function save() {
  if (!open.value || saving.value || loading.value || !ready.value) return;
  error.value = '';
  errors.value = {};
  const username = form.username.trim();
  const nickname = form.nickname.trim();
  if (nickname.length > 64) errors.value.nickname = '昵称不得超过 64 字符';
  if (!editing.value) {
    if (!/^[A-Za-z0-9][A-Za-z0-9_.@-]{2,63}$/.test(username))
      errors.value.username = '用户名须为 3 至 64 位，以字母或数字开头，可包含 . _ @ -';
    const invalid = passwordError(form.password);
    if (invalid) errors.value.password = invalid;
  }
  const sensitive: Pick<UserCreateInput, 'email' | 'mobile'> = {};
  for (const field of fields) {
    const access = metadata.value[field];
    if (!access?.writable) continue;
    if (clearField[field]) {
      sensitive[field] = null;
      continue;
    }
    if (!dirty[field]) continue;
    const value = form[field].trim();
    if (!value && (!editing.value || access.read !== 'RAW')) continue;
    if (value === (currentValues.value[field] ?? '') && access.read === 'RAW') continue;
    if (field === 'email' && value && (value.length > 128 || !/^[^@\s]+@[^@\s]+$/.test(value)))
      errors.value.email = '请填写有效邮箱，最多 128 个字符。';
    if (field === 'mobile' && value.length > 32) errors.value.mobile = '手机号不得超过 32 个字符。';
    sensitive[field] = value || null;
  }
  if (Object.keys(errors.value).length) {
    await nextTick();
    formElement.value?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
    return;
  }
  saving.value = true;
  try {
    if (props.user)
      await updateUser({
        id: props.user.id,
        nickname,
        status: form.status,
        ...sensitive,
      });
    else
      await createUser({
        username,
        password: form.password,
        nickname,
        ...sensitive,
      });
    open.value = false;
    emit('saved', props.user ? undefined : username);
  } catch (cause) {
    error.value = userError(cause, '未确认保存结果，请刷新用户列表核对。');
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
    :description="user ? '当前账号 · ' + user.username : '用户名创建后不可更改。'"
    width="620px"
  >
    <div v-if="error" ref="serverAlert" class="form-error" role="alert" tabindex="-1">
      {{ error }}
      <LxButton v-if="!ready" size="sm" @click="load">重试</LxButton>
    </div>
    <LxEmptyState v-if="loading" mode="loading" />
    <form
      v-else-if="ready"
      id="user-profile-form"
      ref="formElement"
      class="form-grid"
      :inert="saving"
      novalidate
      @submit.prevent="save"
    >
      <label
        >用户名
        <LxInput
          v-model="form.username"
          :disabled="editing"
          aria-label="用户名"
          :invalid="!!errors.username"
          autocomplete="off"
          @update:model-value="changed('username')"
        />
        <span v-if="errors.username" class="field-error" role="alert">{{ errors.username }}</span>
      </label>
      <label v-if="!editing"
        >密码
        <LxInput
          v-model="form.password"
          aria-label="密码"
          type="password"
          :invalid="!!errors.password"
          autocomplete="new-password"
          @update:model-value="changed('password')"
        />
        <span v-if="errors.password" class="field-error" role="alert">{{ errors.password }}</span>
        <span v-else class="field-note">8 至 64 个字符，最多 72 字节。</span>
      </label>
      <label
        >昵称
        <LxInput
          v-model="form.nickname"
          aria-label="昵称"
          :invalid="!!errors.nickname"
          @update:model-value="changed('nickname')"
        />
        <span v-if="errors.nickname" class="field-error" role="alert">{{ errors.nickname }}</span>
      </label>
      <template v-for="field in fields" :key="field">
        <div v-if="visible(field)" class="contact-field">
          <label
            >{{ field === 'email' ? '邮箱' : '手机号' }}
            <LxInput
              :aria-label="field === 'email' ? '邮箱' : '手机号'"
              :disabled="!metadata[field]?.writable || clearField[field]"
              :invalid="!!errors[field]"
              :model-value="metadata[field]?.writable ? form[field] : (currentValues[field] ?? '')"
              :placeholder="metadata[field]?.read === 'RAW' ? '' : '不可查看原文，可填写新值'"
              :type="field === 'email' && metadata[field]?.writable ? 'email' : 'text'"
              @update:model-value="
                form[field] = $event;
                dirty[field] = true;
                changed(field);
              "
            />
            <span v-if="errors[field]" class="field-error" role="alert">{{ errors[field] }}</span>
            <span v-if="metadata[field]?.read === 'MASKED'" class="field-note"
              >当前值已脱敏：{{ currentValues[field] ?? '未填写' }}</span
            >
            <span v-if="!metadata[field]?.writable" class="field-note"
              >无字段修改权限，不会回传该字段</span
            >
          </label>
          <label
            v-if="editing && metadata[field]?.writable && metadata[field]?.read !== 'RAW'"
            class="clear-field"
          >
            <input v-model="clearField[field]" type="checkbox" @change="changed(field)" />
            清除已保存的{{ field === 'email' ? '邮箱' : '手机号' }}
          </label>
        </div>
      </template>
      <label v-if="editing"
        >状态
        <LxSelect
          v-model="form.status"
          :disabled="self"
          :options="[
            { value: 'ACTIVE', label: '启用' },
            { value: 'DISABLED', label: '停用' },
          ]"
          label="用户状态"
        />
        <span v-if="self" class="field-note">不能停用当前登录账号。</span>
        <span v-else-if="form.status !== user?.status" class="field-note"
          >变更状态后当前租户旧会话失效，需重新登录。</span
        >
      </label>
      <p class="field-note form-note">
        邮箱与手机号由独立字段权限控制。不可见字段不展示；未修改或无权修改的字段不会提交，原值保留。
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消 </LxButton>
      <LxButton
        :disabled="loading || !ready"
        :loading="saving"
        variant="primary"
        type="submit"
        form="user-profile-form"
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
  align-content: start;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
  min-width: 0;
}

.contact-field {
  min-width: 0;
}
.form-grid .clear-field {
  display: flex;
  align-items: center;
  margin-top: var(--c-s2);
}
.field-error {
  color: var(--c-danger-fg);
  overflow-wrap: anywhere;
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
