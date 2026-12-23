<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { createTenant, getTenant, updateTenant } from '@/api/tenant';
import LxButton from '@/components/ui/LxButton.vue';
import LxDatePicker from '@/components/ui/LxDatePicker.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { Tenant } from '@/types/system';
import {
  codeError,
  domainError,
  expiryDate,
  expiryValue,
  expired,
  quotaError,
  tenantError,
  tenantKind,
} from '../tenantForm';

const props = defineProps<{ tenant?: Tenant }>();
const emit = defineEmits<{ close: []; saved: [createdCode?: string] }>();
const current = ref<Tenant>();
const form = reactive({
  code: '',
  name: '',
  contact: '',
  phone: '',
  domain: '',
  quota: '',
  date: '',
});
type Field = keyof typeof form;
const errors = ref<Partial<Record<Field, string>>>({});
const formElement = ref<HTMLFormElement>();
const error = ref('');
const loading = ref(false);
const saving = ref(false);
const confirmPast = ref(false);
const platform = computed(() => !!current.value && tenantKind(current.value) === 'PLATFORM');
const ready = computed(() => !props.tenant || !!current.value);
const original = ref('');
const requiresConfirmation = computed(
  () =>
    !!form.date &&
    !platform.value &&
    form.date !== expiryDate(current.value?.expireAt) &&
    expired(form.date + 'T23:59:59+08:00'),
);
const unchanged = computed(() => !!props.tenant && original.value === JSON.stringify(form));
let request = 0;

async function load() {
  const target = props.tenant;
  if (!target || loading.value || saving.value) return;
  const seq = ++request;
  current.value = undefined;
  loading.value = true;
  error.value = '';
  errors.value = {};
  confirmPast.value = false;
  try {
    const value = await getTenant(target.id);
    if (seq !== request) return;
    if (value.tenantCode !== target.tenantCode || value.tenantType !== target.tenantType)
      throw new Error('目标租户已变化，请关闭后刷新列表。');
    Object.assign(form, {
      code: value.tenantCode,
      name: value.tenantName,
      contact: value.contactPerson ?? '',
      phone: value.contactPhone ?? '',
      domain: value.boundDomain ?? '',
      quota: String(value.maxUsers ?? ''),
      date: expiryDate(value.expireAt),
    });
    current.value = value;
    original.value = JSON.stringify(form);
  } catch (cause) {
    if (seq === request) error.value = tenantError(cause, '租户资料加载失败，请重试。');
  } finally {
    if (seq === request) loading.value = false;
  }
}

function edit(field: Field) {
  delete errors.value[field];
  error.value = '';
  if (field === 'date') confirmPast.value = false;
}

function close() {
  if (saving.value) return;
  request++;
  emit('close');
}

async function save() {
  if (!ready.value || loading.value || saving.value || unchanged.value) return;
  const code = form.code.trim(),
    name = form.name.trim(),
    domain = form.domain.trim().toLowerCase();
  const quota = form.quota.trim(),
    contact = form.contact.trim(),
    phone = form.phone.trim();
  const invalid: Partial<Record<Field, string>> = {};
  if (!props.tenant) invalid.code = codeError(code);
  if (!name || name.length > 128) invalid.name = '请填写租户名称，最多 128 个字符。';
  if (contact.length > 64) invalid.contact = '联系人不能超过 64 个字符。';
  if (phone.length > 32) invalid.phone = '联系电话不能超过 32 个字符。';
  invalid.domain = domainError(domain);
  invalid.quota = quotaError(
    quota,
    Number(current.value?.usedAccounts ?? 0),
    current.value?.maxUsers,
  );
  let expireAt: string | null = null;
  try {
    expireAt = platform.value ? null : expiryValue(form.date, current.value?.expireAt);
    if (requiresConfirmation.value && !confirmPast.value)
      invalid.date = '所选日期已过，请确认到期影响。';
  } catch {
    invalid.date = '过期时间无效，请重新选择。';
  }
  errors.value = invalid;
  if (Object.values(invalid).some(Boolean)) {
    await nextTick();
    formElement.value?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus();
    return;
  }
  error.value = '';
  saving.value = true;
  const fields = {
    tenantName: name,
    contactPerson: contact,
    contactPhone: phone,
    boundDomain: domain,
    maxUsers: quota ? Number(quota) : null,
    expireAt,
  };
  try {
    if (current.value) {
      await updateTenant({
        ...fields,
        id: current.value.id,
        expectedRevision: current.value.revision,
      });
      emit('saved');
    } else {
      await createTenant({
        ...fields,
        tenantCode: code,
        tenantType: 'ENTERPRISE',
        isolationMode: 'ROW',
      });
      emit('saved', code);
    }
  } catch (cause) {
    error.value = tenantError(cause, '未确认保存结果，请先刷新列表核对。');
  } finally {
    saving.value = false;
  }
}

onMounted(load);
onBeforeUnmount(() => {
  request++;
});
</script>
<template>
  <LxDialog
    :open="true"
    :title="tenant ? '编辑租户' : '新建租户'"
    :description="
      tenant
        ? '租户编码和隔离方式创建后不可修改。'
        : '只新增企业档案，不会创建管理员或组织。需要首位管理员时，请先由交付操作员使用“开通租户”。'
    "
    width="660px"
    :dismissible="!saving"
    :close-on-outside="false"
    @update:open="
      (v) => {
        if (!v) close();
      }
    "
  >
    <div v-if="error" role="alert" class="feedback">
      <span>{{ error }}</span>
      <LxButton v-if="tenant" size="sm" :disabled="saving" @click="load">{{
        ready ? '重新读取资料' : '重试'
      }}</LxButton>
    </div>
    <p v-if="loading" role="status">正在核对租户资料…</p>
    <form
      v-else-if="ready"
      ref="formElement"
      id="tenant-profile"
      class="profile"
      :inert="saving"
      novalidate
      @submit.prevent="save"
    >
      <label
        ><span>租户编码</span>
        <LxInput
          v-model="form.code"
          aria-label="租户编码"
          :disabled="!!tenant"
          placeholder="例如 acme_01"
          :invalid="!!errors.code"
          autocapitalize="none"
          spellcheck="false"
          @update:model-value="edit('code')"
        />
        <span v-if="errors.code" role="alert">{{ errors.code }}</span>
        <small v-else-if="!tenant">以小写字母开头，创建后不可更改。</small>
      </label>
      <label
        ><span>租户名称</span
        ><LxInput
          v-model="form.name"
          aria-label="租户名称"
          :invalid="!!errors.name"
          @update:model-value="edit('name')"
        />
        <span v-if="errors.name" role="alert">{{ errors.name }}</span>
      </label>
      <label
        ><span>联系人</span
        ><LxInput
          v-model="form.contact"
          aria-label="联系人"
          :invalid="!!errors.contact"
          @update:model-value="edit('contact')"
        />
        <span v-if="errors.contact" role="alert">{{ errors.contact }}</span>
      </label>
      <label
        ><span>联系电话</span
        ><LxInput
          v-model="form.phone"
          aria-label="联系电话"
          type="tel"
          :invalid="!!errors.phone"
          @update:model-value="edit('phone')"
        />
        <span v-if="errors.phone" role="alert">{{ errors.phone }}</span>
      </label>
      <label
        ><span>绑定域名</span
        ><LxInput
          v-model="form.domain"
          aria-label="绑定域名"
          :invalid="!!errors.domain"
          placeholder="app.example.org"
          autocapitalize="none"
          spellcheck="false"
          @update:model-value="edit('domain')"
        />
        <span v-if="errors.domain" role="alert">{{ errors.domain }}</span>
      </label>
      <label
        ><span>账号额度</span
        ><LxInput
          v-model="form.quota"
          aria-label="账号额度"
          inputmode="numeric"
          placeholder="留空不限"
          :invalid="!!errors.quota"
          @update:model-value="edit('quota')"
        />
        <span v-if="errors.quota" role="alert">{{ errors.quota }}</span>
        <small v-else-if="current">已使用 {{ current.usedAccounts }} 个，含停用账号。</small>
      </label>
      <div v-if="platform" class="meta"><span>有效期</span><strong>平台租户长期有效</strong></div>
      <div v-else class="date-field">
        <label for="tenant-expiry">过期时间</label>
        <LxDatePicker
          id="tenant-expiry"
          v-model="form.date"
          aria-label="过期时间"
          :aria-invalid="!!errors.date"
          max="9999-12-31"
          clearable
          @update:model-value="edit('date')"
        />
        <span v-if="errors.date" role="alert">{{ errors.date }}</span>
        <small>留空长期有效。改选日期后于当天 23:59:59（北京时间）到期。</small>
      </div>
      <div class="meta">
        <span>租户类型 / 隔离模式</span
        ><strong
          >{{ platform ? '平台租户' : '企业租户' }} ·
          {{
            !current || current.isolationMode === 'ROW' ? '共享库（ROW）' : current.isolationMode
          }}</strong
        >
      </div>
      <label v-if="requiresConfirmation" class="confirm"
        ><input
          v-model="confirmPast"
          type="checkbox"
          aria-label="确认设置过去的日期"
          @change="delete errors.date"
        />已知该日期已过，保存后企业账号将无法登录。</label
      >
    </form>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="close">取消</LxButton>
      <LxButton
        type="submit"
        form="tenant-profile"
        variant="primary"
        :disabled="!ready || loading || unchanged"
        :loading="saving"
        >保存</LxButton
      >
    </template>
  </LxDialog>
</template>
<style scoped lang="scss">
.profile {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--c-s4);
  font-size: var(--c-text-md);
  label,
  .date-field,
  .meta {
    min-width: 0;
    display: grid;
    align-content: start;
    gap: var(--c-s2);
  }
  small {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-normal);
  }
  strong {
    font-weight: 500;
    line-height: var(--c-h-control);
  }
  .confirm {
    display: flex;
    align-items: center;
    grid-column: 1/-1;
    color: var(--c-warning-fg);
  }
}
[role='alert'] {
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
  overflow-wrap: anywhere;
}
.date-field :deep(input[type='date']) {
  box-sizing: border-box;
  width: 100%;
  min-width: 0;
  height: var(--c-h-control);
  padding: 0 var(--c-s3);
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  background: var(--c-paper);
  color: var(--c-ink-900);
  font: inherit;
  &:focus-visible {
    outline: none;
    border-color: var(--c-brand-500);
    box-shadow: var(--c-focus-ring);
  }
  &[aria-invalid='true'] {
    border-color: var(--c-danger-fg);
  }
}
.date-field :deep(.lx-date-picker:has(.lx-date-picker__clear) input) {
  padding-right: var(--c-s10);
}
.feedback {
  margin: 0 0 var(--c-s3);
  padding: var(--c-s3);
  display: flex;
  gap: var(--c-s2);
  flex-wrap: wrap;
  background: var(--c-danger-bg);
  border-radius: var(--c-r-sm);
  align-items: center;
  justify-content: space-between;
}
@media (max-width: 620px) {
  .profile {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
