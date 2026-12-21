<script lang="ts" setup>
import { computed, reactive, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxInputNumber from '@/components/ui/LxInputNumber.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import type {
  OpenApiRoute,
  OpenApiRouteCreateInput,
  OpenApiRouteUpdateInput,
  UpstreamNode,
} from '@/types/apikey';

const props = withDefaults(
  defineProps<{
    mode: 'create' | 'edit';
    initial?: OpenApiRoute | null;
    saving?: boolean;
    serverError?: string;
  }>(),
  { initial: null, saving: false, serverError: '' },
);

const emit = defineEmits<{
  submit: [payload: OpenApiRouteCreateInput | OpenApiRouteUpdateInput];
}>();

const open = defineModel<boolean>('open', { default: false });
const formError = ref('');
const form = reactive({
  routeKey: '',
  routeName: '',
  module: '',
  httpMethod: 'GET',
  uri: '',
  hosts: '',
  hostHeader: '',
  aclEnabled: true,
  remark: '',
  upstreamNodes: [] as Array<{ host: string; port: number; weight: number }>,
});

const isEdit = computed(() => props.mode === 'edit');
const methodOptions = ['GET', 'POST', 'PUT', 'DELETE', 'PATCH'].map((value) => ({
  value,
  label: value,
}));

watch(
  () => open.value,
  (value) => {
    if (!value) return;
    formError.value = '';
    const source = props.initial;
    Object.assign(form, {
      routeKey: source?.routeKey ?? '',
      routeName: source?.routeName ?? '',
      module: source?.module ?? '',
      httpMethod: source?.httpMethod ?? 'GET',
      uri: source?.uri ?? '/',
      hosts: (source?.hosts ?? []).join(', '),
      hostHeader: source?.hostHeader ?? '',
      aclEnabled: source ? source.aclEnabled : true,
      remark: source?.remark ?? '',
      upstreamNodes: source?.upstreamNodes?.length
        ? source.upstreamNodes.map((node) => ({ ...node }))
        : [{ host: '', port: 8080, weight: 1 }],
    });
  },
  { immediate: true },
);

function addNode() {
  form.upstreamNodes.push({ host: '', port: 8080, weight: 1 });
}

function removeNode(index: number) {
  if (form.upstreamNodes.length <= 1) return;
  form.upstreamNodes.splice(index, 1);
}

function submit() {
  formError.value = '';
  if (!form.routeKey.trim()) {
    formError.value = '请填写路由标识';
    return;
  }
  if (!/^[a-z][a-z0-9_]{1,63}$/.test(form.routeKey.trim())) {
    formError.value = '路由标识必须是小写字母开头，仅含小写字母、数字、下划线，长度 2~64';
    return;
  }
  if (!form.routeName.trim()) {
    formError.value = '请填写路由名称';
    return;
  }
  if (!form.uri.trim().startsWith('/')) {
    formError.value = '路由路径必须以 / 开头';
    return;
  }
  if (!form.upstreamNodes.length) {
    formError.value = '至少需要一个上游节点';
    return;
  }
  const nodes: UpstreamNode[] = [];
  for (const [index, node] of form.upstreamNodes.entries()) {
    if (!node.host.trim()) {
      formError.value = `第 ${index + 1} 个上游节点缺少 host`;
      return;
    }
    if (!node.port || node.port < 1 || node.port > 65535) {
      formError.value = `第 ${index + 1} 个上游节点端口必须在 1~65535`;
      return;
    }
    if (!node.weight || node.weight < 1) {
      formError.value = `第 ${index + 1} 个上游节点权重必须大于 0`;
      return;
    }
    nodes.push({ host: node.host.trim(), port: Number(node.port), weight: Number(node.weight) });
  }
  const base: OpenApiRouteCreateInput = {
    routeKey: form.routeKey.trim(),
    routeName: form.routeName.trim(),
    module: form.module.trim() || undefined,
    httpMethod: form.httpMethod,
    uri: form.uri.trim(),
    hosts: form.hosts
      .split(',')
      .map((host) => host.trim())
      .filter(Boolean),
    upstreamNodes: nodes,
    hostHeader: form.hostHeader.trim() || undefined,
    aclEnabled: form.aclEnabled,
    remark: form.remark.trim() || undefined,
  };
  if (isEdit.value && props.initial) {
    emit('submit', { ...base, id: props.initial.id });
  } else {
    emit('submit', base);
  }
}

defineOptions({ name: 'OpenApiRouteFormDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :description="
      isEdit
        ? '修改路由匹配与上游配置；保存后需重新同步 API 路由才会生效。'
        : '保存后点击“同步 API 路由”写入 APISIX 并启用 ACL。'
    "
    :dismissible="!saving"
    :title="isEdit ? '编辑 API 路由' : '新建 API 路由'"
    placement="right"
    width="620px"
  >
    <form class="route-form" @submit.prevent="submit">
      <div class="route-form__grid">
        <label class="route-field">
          <span>路由标识 <i>*</i></span>
          <LxInput
            v-model="form.routeKey"
            :disabled="isEdit"
            autocomplete="off"
            placeholder="如 user_page"
          />
        </label>
        <label class="route-field">
          <span>路由名称 <i>*</i></span>
          <LxInput v-model="form.routeName" placeholder="如 用户分页查询" />
        </label>
        <label class="route-field">
          <span>所属模块</span>
          <LxInput v-model="form.module" placeholder="如 system / order" />
        </label>
        <div class="route-field">
          <span>HTTP 方法 <i>*</i></span>
          <LxSelect v-model="form.httpMethod" :options="methodOptions" label="HTTP 方法" />
        </div>
        <label class="route-field route-field--full">
          <span>路由路径 <i>*</i></span>
          <LxInput v-model="form.uri" placeholder="/system/user/page" />
        </label>
        <label class="route-field">
          <span>Hosts（逗号分隔，可选）</span>
          <LxInput v-model="form.hosts" placeholder="api.example.com" />
        </label>
        <label class="route-field">
          <span>上游 Host（可选）</span>
          <LxInput v-model="form.hostHeader" placeholder="demo.local" />
        </label>
        <div class="route-field route-field--full route-switch">
          <div>
            <strong>启用 ACL</strong>
            <p>关闭后该路由同步为停用，避免出现无 ACL 的裸路由。</p>
          </div>
          <LxSwitch v-model="form.aclEnabled" label="启用 ACL" />
        </div>

        <div class="route-field route-field--full">
          <div class="route-nodes__header">
            <span>上游节点 <i>*</i></span>
            <LxButton size="sm" variant="secondary" @click="addNode">添加节点</LxButton>
          </div>
          <div class="route-nodes">
            <div v-for="(node, index) in form.upstreamNodes" :key="index" class="route-node">
              <LxInput v-model="node.host" :placeholder="`节点 ${index + 1} host`" />
              <LxInputNumber v-model="node.port" :max="65535" :min="1" placeholder="端口" />
              <LxInputNumber v-model="node.weight" :max="1000" :min="1" placeholder="权重" />
              <LxButton
                :disabled="form.upstreamNodes.length <= 1"
                size="sm"
                variant="danger"
                @click="removeNode(index)"
                >移除
              </LxButton>
            </div>
          </div>
        </div>

        <label class="route-field route-field--full">
          <span>备注</span>
          <LxInput v-model="form.remark" placeholder="接口用途或调用方说明" />
        </label>
      </div>
      <p v-if="formError || serverError" class="route-form__error" role="alert">
        {{ formError || serverError }}
      </p>
    </form>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton :loading="saving" variant="primary" @click="submit">
        {{ isEdit ? '保存修改' : '保存路由' }}
      </LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.route-form__grid {
  display: grid;
  gap: var(--c-s4);
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.route-field {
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

.route-switch {
  display: flex;
  padding: var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);

  strong {
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
  }

  p {
    margin: 4px 0 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}

.route-nodes__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
}

.route-nodes {
  display: grid;
  gap: var(--c-s2);
}

.route-node {
  display: grid;
  align-items: center;
  gap: var(--c-s2);
  grid-template-columns: minmax(0, 1.5fr) 96px 96px auto;
}

.route-form__error {
  margin: var(--c-s4) 0 0;
  padding: var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

@media (max-width: 640px) {
  .route-form__grid {
    grid-template-columns: 1fr;
  }

  .route-node {
    grid-template-columns: 1fr;
  }
}
</style>
