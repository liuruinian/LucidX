<script lang="ts" setup>
import {computed, reactive, ref, watch} from 'vue';
import {debugApiKeyRequest} from '@/api/apikey';
import {createApisixHmacHeaders, type ApiKeySignedHeaders} from '@/composables/useApiKeySign';
import {toast} from '@/composables/useToast';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxSelect from '@/components/ui/LxSelect.vue';
import type {ApiKeyDebugResult, ApiKeyItem} from '@/types/apikey';

const props = withDefaults(defineProps<{ item?: ApiKeyItem | null }>(), {item: null});
const open = defineModel<boolean>('open', {default: false});

const form = reactive({
  secret: '',
  method: 'GET',
  path: '/',
  body: '',
});
const error = ref('');
const signing = ref(false);
const sending = ref(false);
const signed = ref<ApiKeySignedHeaders | null>(null);
const result = ref<ApiKeyDebugResult | null>(null);

const methodOptions = ['GET', 'POST', 'PUT', 'DELETE', 'PATCH'].map((value) => ({
  value,
  label: value,
}));
const appKey = computed(() => props.item?.appKey ?? '');

watch(
  () => open.value,
  (value) => {
    if (!value) return;
    Object.assign(form, {secret: '', method: 'GET', path: '/', body: ''});
    error.value = '';
    signed.value = null;
    result.value = null;
  },
  {immediate: true},
);

function validate() {
  error.value = '';
  if (!appKey.value) {
    error.value = '缺少 AppKey';
    return false;
  }
  if (!form.secret.trim()) {
    error.value = '请输入调用方 Secret（仅在浏览器内存中使用，不会保存）';
    return false;
  }
  if (!form.path.trim().startsWith('/')) {
    error.value = '请求路径必须以 / 开头，且不能包含协议或主机名';
    return false;
  }
  return true;
}

async function generateHeaders(showToast = true) {
  if (!validate()) return null;
  signing.value = true;
  try {
    const headers = await createApisixHmacHeaders({
      appKey: appKey.value,
      secret: form.secret.trim(),
      method: form.method,
      path: form.path.trim(),
    });
    signed.value = headers;
    if (showToast) toast('签名头已生成，5 分钟内有效', {type: 'success'});
    return headers;
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '签名生成失败';
    return null;
  } finally {
    signing.value = false;
  }
}

async function sendRequest() {
  const headers = await generateHeaders(false);
  if (!headers) return;
  sending.value = true;
  result.value = null;
  try {
    result.value = await debugApiKeyRequest({
      method: form.method,
      path: form.path.trim(),
      headers: {Date: headers.Date, Authorization: headers.Authorization},
      body: form.method === 'GET' || form.method === 'HEAD' ? undefined : form.body,
    });
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '请求调试失败';
  } finally {
    sending.value = false;
  }
}

async function copy(text: string, label: string) {
  try {
    await navigator.clipboard.writeText(text);
    toast(`${label}已复制`, {type: 'success'});
  } catch {
    toast('复制失败，请手动选择文本复制', {type: 'error'});
  }
}

function prettyHeaders(headers: Record<string, string[]>) {
  return Object.entries(headers)
    .map(([key, values]) => `${key}: ${values.join(', ')}`)
    .join('\n');
}

defineOptions({name: 'ApiKeyDebugDialog'});
</script>

<template>
  <LxDialog
    v-model:open="open"
    :description="`${props.item?.customerName ?? ''} · ${appKey || '—'}；调试请求经后端代理到 APISIX 网关。`"
    placement="right"
    title="签名工具 / 请求调试"
    width="680px"
  >
    <div class="debug">
      <section class="debug__section">
        <h3>1. 调用参数</h3>
        <div class="debug__grid">
          <label class="debug-field debug-field--full">
            <span>AppKey</span>
            <LxInput :model-value="appKey" disabled/>
          </label>
          <label class="debug-field debug-field--full">
            <span>Secret（仅浏览器内存，不落库）</span>
            <LxInput
              v-model="form.secret"
              autocomplete="off"
              placeholder="输入创建/更新副本时保存的 Secret"
              show-password
              type="password"
            />
          </label>
          <div class="debug-field">
            <span>Method</span>
            <LxSelect v-model="form.method" :options="methodOptions" label="请求方法"/>
          </div>
          <label class="debug-field">
            <span>Path</span>
            <LxInput v-model="form.path" placeholder="/system/user/page"/>
          </label>
          <label class="debug-field debug-field--full">
            <span>Body（GET/HEAD 会忽略）</span>
            <textarea
              v-model="form.body"
              class="debug-textarea"
              placeholder="请求体 JSON"
              rows="3"
            />
          </label>
        </div>
        <p v-if="error" class="debug__error" role="alert">{{ error }}</p>
        <div class="debug__buttons">
          <LxButton :loading="signing" variant="secondary" @click="generateHeaders(true)"
          >生成签名头
          </LxButton
          >
          <LxButton :loading="sending" variant="primary" @click="sendRequest"
          >发送调试请求
          </LxButton
          >
        </div>
      </section>

      <section v-if="signed" class="debug__section">
        <div class="debug__section-header">
          <h3>2. 签名结果</h3>
          <LxButton size="sm" variant="ghost" @click="copy(signed.curl, 'curl 命令')"
          >复制 curl
          </LxButton
          >
        </div>
        <div class="debug__code">
          <div class="debug__code-row">
            <span>Date</span>
            <code>{{ signed.Date }}</code>
            <LxButton size="sm" variant="ghost" @click="copy(signed.Date, 'Date')">复制</LxButton>
          </div>
          <div class="debug__code-row">
            <span>Authorization</span>
            <code>{{ signed.Authorization }}</code>
            <LxButton size="sm" variant="ghost" @click="copy(signed.Authorization, 'Authorization')"
            >复制
            </LxButton
            >
          </div>
          <pre class="debug__pre">{{ signed.curl }}</pre>
        </div>
        <p class="debug__hint">
          APISIX 默认时钟偏移窗口为 300 秒；签名过期后重新生成即可。签名不对应时返回
          401，未授权或未绑定返回 403。
        </p>
      </section>

      <section v-if="result" class="debug__section">
        <h3>3. 调试响应</h3>
        <div class="debug__result-meta">
          <span :data-ok="result.status >= 200 && result.status < 300" class="debug__status">
            HTTP {{ result.status }}
          </span>
          <span>{{ result.elapsedMs }} ms</span>
        </div>
        <details class="debug__details">
          <summary>响应头（{{ Object.keys(result.headers).length }}）</summary>
          <pre class="debug__pre">{{ prettyHeaders(result.headers) }}</pre>
        </details>
        <pre class="debug__pre debug__pre--body">{{ result.body || '（空响应体）' }}</pre>
      </section>
    </div>
  </LxDialog>
</template>

<style lang="scss" scoped>
.debug {
  display: grid;
  gap: var(--c-s5);
}

.debug__section {
  display: grid;
  gap: var(--c-s3);

  h3 {
    margin: 0;
    color: var(--c-ink-900);
    font-size: var(--c-text-lg);
    font-weight: 600;
  }
}

.debug__section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
}

.debug__grid {
  display: grid;
  gap: var(--c-s3);
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.debug-field {
  display: grid;
  gap: 6px;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);

  &--full {
    grid-column: 1 / -1;
  }
}

.debug-textarea {
  width: 100%;
  min-height: 76px;
  padding: var(--c-s2) var(--c-s3);
  resize: vertical;
  border: 1px solid var(--c-control-border);
  border-radius: var(--c-r-sm);
  outline: none;
  background: var(--c-paper);
  color: var(--c-ink-900);
  font-family: var(--c-font-mono);
  font-size: var(--c-text-sm);
  line-height: 1.6;

  &:focus-visible {
    border-color: var(--c-brand-500);
    box-shadow: var(--c-focus-ring);
  }
}

.debug__buttons {
  display: flex;
  justify-content: flex-end;
  gap: var(--c-s2);
}

.debug__error {
  margin: 0;
  padding: var(--c-s3);
  border: 1px solid var(--c-danger-fg);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-size: var(--c-text-sm);
}

.debug__code {
  display: grid;
  gap: var(--c-s2);
}

.debug__code-row {
  display: grid;
  align-items: center;
  gap: var(--c-s2);
  grid-template-columns: 104px minmax(0, 1fr) auto;

  span {
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  code {
    overflow: hidden;
    padding: 6px 8px;
    border-radius: 4px;
    background: var(--c-sunken);
    color: var(--c-ink-900);
    font-family: var(--c-font-mono);
    font-size: 12px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.debug__pre {
  margin: 0;
  padding: var(--c-s3);
  overflow: auto;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);
  color: var(--c-ink-700);
  font-family: var(--c-font-mono);
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;

  &--body {
    max-height: 260px;
  }
}

.debug__hint {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
  line-height: 1.6;
}

.debug__result-meta {
  display: flex;
  align-items: center;
  gap: var(--c-s3);
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.debug__status {
  display: inline-flex;
  padding: 3px 8px;
  border-radius: 4px;
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  font-family: var(--c-font-mono);
  font-weight: 600;

  &[data-ok='true'] {
    background: var(--c-success-bg);
    color: var(--c-success-fg);
  }
}

.debug__details summary {
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
  cursor: pointer;
}

.debug__details .debug__pre {
  margin-top: var(--c-s2);
}

@media (max-width: 640px) {
  .debug__grid {
    grid-template-columns: 1fr;
  }

  .debug__code-row {
    grid-template-columns: 1fr;
  }
}
</style>
