<script lang="ts" setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';

import { getPackageOptions } from '@/api/package';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import { toast } from '@/composables/useToast';
import type { ProductPackageOption } from '@/types/system';
import { useProvisionTenant } from '../useProvisionTenant';
import { tenantError } from '../tenantForm';

defineOptions({ name: 'ProvisionTenantDialog' });

const open = defineModel<boolean>('open', { required: true });
const emit = defineEmits<{ saved: [tenantCode: string] }>();
const confirmation = ref('');
const mismatch = ref(false);

const { form, saving, error, save } = useProvisionTenant();
const packages = ref<ProductPackageOption[]>([]);
const loading = ref(false);
const packageError = ref('');

const options = computed(() =>
  packages.value.map((item) => ({
    value: item.id,
    label: `${item.packageName}（${item.packageCode}）`,
  })),
);
const unavailable = computed(() => loading.value || !options.value.length || !!packageError.value);

async function loadPackages() {
  loading.value = true;
  packageError.value = '';
  try {
    packages.value = await getPackageOptions();
  } catch (cause) {
    packageError.value = tenantError(cause, '加载产品包失败，请重试。');
  } finally {
    loading.value = false;
  }
}

async function submit() {
  if (unavailable.value || saving.value || !open.value) {
    return;
  }
  mismatch.value = confirmation.value !== form.password;
  if (mismatch.value) {
    error.value = '两次输入的密码不一致，请重新确认。';
    return;
  }
  const created = await save();
  if (created) {
    confirmation.value = '';
    toast(`租户 ${form.tenantCode.trim()} 已开通，首位管理员可登录。`, { type: 'success' });
    open.value = false;
    emit('saved', form.tenantCode.trim());
  }
}

onMounted(loadPackages);

onBeforeUnmount(() => {
  form.password = '';
  confirmation.value = '';
});
</script>

<template>
  <LxDialog
    v-model:open="open"
    :dismissible="!saving"
    :close-on-outside="false"
    description="创建企业租户、根组织和管理部，按所选产品包授权首位管理员，并发送站内欢迎消息。"
    width="630px"
    title="开通租户"
  >
    <form class="provision" @submit.prevent="submit">
      <label>
        <span>租户编码</span>
        <LxInput
          v-model="form.tenantCode"
          aria-label="租户编码"
          :disabled="saving"
          maxlength="64"
        />
      </label>
      <label>
        <span>租户名称</span>
        <LxInput
          v-model="form.tenantName"
          aria-label="租户名称"
          :disabled="saving"
          maxlength="128"
        />
      </label>
      <label class="wide">
        <span>产品包</span>
        <LxSelect
          v-model="form.packageId"
          :disabled="saving || unavailable"
          filterable
          label="开通产品包"
          :options="options"
          :placeholder="loading ? '正在加载产品包' : '选择初始授权范围'"
        />
      </label>
      <div v-if="unavailable && !loading" class="wide" role="alert">
        <span>{{ packageError || '暂无可用产品包' }}</span>
        <LxButton size="sm" @click="loadPackages">重新加载</LxButton>
      </div>
      <label class="wide">
        <span>组织名称</span>
        <LxInput
          v-model="form.organizationName"
          aria-label="组织名称"
          :disabled="saving"
          maxlength="128"
        />
      </label>
      <label class="wide">
        <span>管理员账号</span>
        <LxInput
          v-model="form.username"
          aria-label="管理员账号"
          autocomplete="off"
          :disabled="saving"
          maxlength="64"
        />
      </label>
      <label>
        <span>初始密码</span>
        <LxInput
          v-model="form.password"
          aria-label="初始密码"
          autocomplete="new-password"
          :disabled="saving"
          maxlength="64"
          placeholder="12 至 64 个字符，最多 72 字节"
          type="password"
          @update:model-value="mismatch = false"
        />
      </label>
      <label>
        <span>确认密码</span>
        <LxInput
          v-model="confirmation"
          aria-label="确认密码"
          autocomplete="new-password"
          :disabled="saving"
          :invalid="mismatch"
          maxlength="64"
          type="password"
          @update:model-value="
            mismatch = false;
            error = '';
          "
        />
      </label>
      <p v-if="error" class="wide" role="alert">{{ error }}</p>
      <p class="wide hint">
        如遇网络中断，请保持表单内容不变并重试。关闭弹窗后请先核对租户是否已开通。
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :disabled="unavailable" :loading="saving" variant="primary" @click="submit"
        >确认开通</LxButton
      >
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.provision {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 190px), 1fr));
  gap: var(--c-s4);

  label {
    display: grid;
    gap: var(--c-s2);
    min-width: 0;
  }

  .wide {
    grid-column: 1 / -1;
    margin: 0;
  }

  .hint {
    color: var(--c-ink-700);
    font-size: var(--c-text-sm);
  }

  [role='alert'] {
    color: var(--c-danger-fg);
  }
}
</style>
