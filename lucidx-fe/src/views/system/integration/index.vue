<script lang="ts" setup>
import { computed, onMounted, ref } from 'vue';

import { getApiKeyPage } from '@/api/apikey';
import { connectIntegration, loadIntegrations, revokeIntegration } from '@/api/extensions';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect, { type LxSelectOption } from '@/components/ui/LxSelect.vue';
import { toast } from '@/composables/useToast';
import { useAuthStore } from '@/stores/auth';
import type { IntegrationCatalog, ReceiptChannel } from '@/types/extensions';

import ExtensionPage from '../ExtensionPage.vue';
import { useExtensionAction } from '../useExtensionAction';

defineOptions({ name: 'IntegrationView' });

const labels: Record<ReceiptChannel, string> = {
  IN_APP: '站内信',
  SMS: '短信',
  SMTP: '邮件',
  WEBHOOK: 'Webhook',
  ARCHIVE: '私有对象存储',
};

const auth = useAuthStore();
const { busy, error, run } = useExtensionAction();
const catalog = ref<IntegrationCatalog>({ grants: [], channels: [] });
const bindings = ref<LxSelectOption[]>([]);
const keyword = ref('');
const keyId = ref('');
const label = ref('');
const channel = ref<ReceiptChannel>('IN_APP');
const target = ref<IntegrationCatalog['grants'][number]>();
const confirming = ref(false);

const channels = computed(() =>
  catalog.value.channels.map((value) => ({ value, label: labels[value] })),
);
const canAuthorize = computed(() => auth.hasPermission('system:apikey:authorize'));
const canConnect = computed(
  () => canAuthorize.value && auth.hasPermission('system:integration:connect'),
);

async function findBindings() {
  keyId.value = '';
  bindings.value = [];
  const page = await getApiKeyPage({
    pageNum: 1,
    pageSize: 50,
    filters: {},
    keyword: keyword.value.trim(),
    status: 1,
    bindStatus: 1,
  });

  const issued = new Set(catalog.value.grants.map((grant) => grant.keyId));
  bindings.value = page.records
    .filter((binding) => binding.syncStatus === 'SYNCED' && !issued.has(binding.id))
    .map((binding) => ({
      value: binding.id,
      label: `${binding.customerName} · ${binding.customerCode}`,
    }));
}

async function refresh() {
  if (!auth.hasPermission('system:apikey:list')) {
    throw new Error('请联系管理员开通 API-Key 列表权限');
  }
  catalog.value = await loadIntegrations();
  if (canConnect.value) {
    await findBindings();
  }
}

function connect() {
  return run(async () => {
    await connectIntegration({
      keyId: keyId.value,
      channel: channel.value,
      label: label.value.trim(),
    });
    label.value = '';
    keyId.value = '';
    toast('接入授权已登记，回执已入队', { type: 'success' });
    await refresh();
  });
}

function confirm(grant: IntegrationCatalog['grants'][number]) {
  target.value = grant;
  confirming.value = true;
}

function revoke() {
  return run(async () => {
    if (!target.value) {
      throw new Error('请选择接入授权');
    }

    await revokeIntegration(target.value.id);
    confirming.value = false;
    target.value = undefined;
    toast('状态查询授权已撤销', { type: 'success' });
    await refresh();
  });
}

onMounted(() => run(refresh));
</script>

<template>
  <ExtensionPage
    :busy="busy"
    :error="error"
    subtitle="管理 GET /open/lucidx/v1/status 的只读授权。开放入口需要运维人员单独启用。"
    title="集成管理"
    @refresh="run(refresh)"
  >
    <div class="columns">
      <section class="panel">
        <h2>已登记授权</h2>
        <p>绑定变更、同步失败或账号停用后，原授权即使仍在列表中也无法使用。</p>
        <p v-if="!catalog.grants.length && !busy && !error">暂无接入授权</p>
        <div v-for="grant in catalog.grants" :key="grant.id" class="entry">
          <div>
            <strong>{{ grant.label }}</strong>
            <p>绑定 {{ grant.keyId }} · {{ labels[grant.channel] }}</p>
          </div>
          <LxButton
            v-if="canAuthorize"
            v-perm="'system:integration:revoke'"
            size="sm"
            variant="danger"
            @click="confirm(grant)"
            >撤销授权</LxButton
          >
        </div>
      </section>
      <section v-if="canConnect" class="panel">
        <h2>新增授权</h2>
        <p>选择已启用、绑定且同步成功的 API-Key。回执发往绑定账号或管理员配置的渠道。</p>
        <div class="fields">
          <label>
            查找绑定
            <LxInput
              v-model="keyword"
              placeholder="客户名称或编号"
              @keydown.enter.prevent="run(findBindings)"
            />
          </label>
          <LxButton @click="run(findBindings)">查询绑定</LxButton>
        </div>
        <div class="fields">
          <div class="field">
            API-Key 绑定
            <LxSelect v-model="keyId" :options="bindings" label="API-Key 绑定" />
          </div>
          <div class="field">
            授权回执
            <LxSelect v-model="channel" :options="channels" label="授权回执" />
          </div>
        </div>
        <div class="fields">
          <label>接入标签<LxInput v-model="label" maxlength="48" /></label>
          <LxButton :disabled="!keyId || !label.trim()" variant="primary" @click="connect">
            授予状态查询
          </LxButton>
        </div>
      </section>
    </div>
    <LxDialog
      v-model:open="confirming"
      :description="`撤销“${target?.label}”的状态查询权限，保留原 API-Key 和其他路由授权。`"
      :dismissible="!busy"
      title="撤销状态查询"
    >
      <p v-if="error" role="alert">{{ error }}</p>
      <template #footer>
        <LxButton :disabled="busy" @click="confirming = false">取消</LxButton>
        <LxButton :loading="busy" variant="danger" @click="revoke">确认撤销</LxButton>
      </template>
    </LxDialog>
  </ExtensionPage>
</template>
