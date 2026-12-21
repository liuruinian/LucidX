<script lang="ts" setup>
import { computed, reactive, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import type { ApiKeyCreateInput, ApiKeyItem, ApiKeyUpdateInput } from '@/types/apikey';

const props = withDefaults(
  defineProps<{
    mode: 'create' | 'edit';
    initial?: ApiKeyItem | null;
    saving?: boolean;
    serverError?: string;
  }>(),
  { initial: null, saving: false, serverError: '' },
);

const emit = defineEmits<{
  submit: [payload: ApiKeyCreateInput | ApiKeyUpdateInput];
}>();

const open = defineModel<boolean>('open', { default: false });
const formError = ref('');
const form = reactive({
  customerCode: '',
  customerName: '',
  customerType: '',
  contactPerson: '',
  contactPhone: '',
  contactEmail: '',
  region: '',
  remark: '',
  extJson: '',
});

const isEdit = computed(() => props.mode === 'edit');

watch(
  () => open.value,
  (value) => {
    if (!value) return;
    formError.value = '';
    const source = props.initial;
    Object.assign(form, {
      customerCode: source?.customerCode ?? '',
      customerName: source?.customerName ?? '',
      customerType: source?.customerType ?? '',
      contactPerson: source?.contactPerson ?? '',
      contactPhone: source?.contactPhone ?? '',
      contactEmail: source?.contactEmail ?? '',
      region: source?.region ?? '',
      remark: source?.remark ?? '',
      extJson: source?.extJson ?? '',
    });
  },
  { immediate: true },
);

function submit() {
  formError.value = '';
  if (!form.customerCode.trim()) {
    formError.value = '请填写客户编码';
    return;
  }
  if (!form.customerName.trim()) {
    formError.value = '请填写客户名称';
    return;
  }
  if (form.extJson.trim()) {
    try {
      const parsed = JSON.parse(form.extJson);
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
        formError.value = '扩展 JSON 必须是对象';
        return;
      }
    } catch {
      formError.value = '扩展 JSON 不是合法 JSON';
      return;
    }
  }
  const base: ApiKeyCreateInput = {
    customerCode: form.customerCode.trim(),
    customerName: form.customerName.trim(),
    customerType: form.customerType.trim() || undefined,
    contactPerson: form.contactPerson.trim() || undefined,
    contactPhone: form.contactPhone.trim() || undefined,
    contactEmail: form.contactEmail.trim() || undefined,
    region: form.region.trim() || undefined,
    remark: form.remark.trim() || undefined,
    extJson: form.extJson.trim() || undefined,
  };
  if (isEdit.value && props.initial) {
    const { customerCode: _customerCode, ...rest } = base;
    void _customerCode;
    emit('submit', { ...rest, id: props.initial.id });
  } else {
    emit('submit', base);
  }
}

defineOptions({ name: 'ApiKeyFormDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :description="
      isEdit
        ? '修改客户资料与备注；AppKey 与归属租户不可修改。'
        : '创建后将自动同步 APISIX Consumer 与 HMAC 凭证。'
    "
    :dismissible="!saving"
    :title="isEdit ? '编辑 API Key' : '新建 API Key'"
    placement="right"
    width="560px"
  >
    <form class="ak-form" @submit.prevent="submit">
      <div class="ak-form__grid">
        <label class="ak-field">
          <span>客户编码 <i>*</i></span>
          <LxInput
            v-model="form.customerCode"
            :disabled="isEdit"
            autocomplete="off"
            placeholder="如 1020008142530022"
          />
        </label>
        <label class="ak-field">
          <span>客户名称 <i>*</i></span>
          <LxInput v-model="form.customerName" autocomplete="off" placeholder="客户或企业名称" />
        </label>
        <label class="ak-field">
          <span>客户类型</span>
          <LxInput v-model="form.customerType" placeholder="ENTERPRISE / PARTNER" />
        </label>
        <label class="ak-field">
          <span>联系人</span>
          <LxInput v-model="form.contactPerson" placeholder="联系人姓名" />
        </label>
        <label class="ak-field">
          <span>联系电话</span>
          <LxInput v-model="form.contactPhone" placeholder="手机或座机" />
        </label>
        <label class="ak-field">
          <span>联系邮箱</span>
          <LxInput v-model="form.contactEmail" placeholder="name@example.com" type="email" />
        </label>
        <label class="ak-field">
          <span>所属区域</span>
          <LxInput v-model="form.region" placeholder="如 华东" />
        </label>
        <label class="ak-field ak-field--full">
          <span>备注</span>
          <LxInput v-model="form.remark" placeholder="用途、归属项目或注意事项" />
        </label>
        <label class="ak-field ak-field--full">
          <span>扩展 JSON（可选，对象，≤ 8192 字节）</span>
          <textarea
            v-model="form.extJson"
            class="ak-textarea ak-textarea--mono"
            placeholder="扩展 JSON 对象"
            rows="4"
          />
        </label>
      </div>
      <p v-if="formError || serverError" class="ak-form__error" role="alert">
        {{ formError || serverError }}
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :loading="saving" variant="primary" @click="submit">
        {{ isEdit ? '保存修改' : '创建并同步凭证' }}
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.ak-form__grid {
  display: grid;
  gap: var(--c-s4);
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.ak-field {
  display: grid;
  gap: 6px;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  i {
    color: var(--c-danger-fg);
    font-style: normal;
  }

  &--full {
    grid-column: 1 / -1;
  }
}

.ak-textarea {
  width: 100%;
  min-height: 84px;
  padding: var(--c-s2) var(--c-s3);
  resize: vertical;
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  outline: none;
  background: var(--c-paper);
  color: var(--c-ink-900);
  font-family: inherit;
  font-size: var(--c-text-md);
  line-height: 1.6;

  &:focus-visible {
    border-color: var(--c-brand-500);
    box-shadow: var(--c-focus-ring);
  }

  &--mono {
    font-family: var(--c-font-mono);
    font-size: var(--c-text-sm);
  }
}

.ak-form__error {
  margin: var(--c-s4) 0 0;
  padding: var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

@media (max-width: 640px) {
  .ak-form__grid {
    grid-template-columns: 1fr;
  }
}
</style>
