<script lang="ts" setup>
import { ref, watch } from 'vue';
import { bindUserOidc, getUserOidcBindings, unbindUserOidc } from '@/api/user';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxEmptyState from '@/components/patterns/LxEmptyState.vue';
import type { OidcBinding, User } from '@/types/system';

const props = defineProps<{ user?: User }>();
const open = defineModel<boolean>('open', { default: false });
const emit = defineEmits<{ saved: [] }>();
const loading = ref(false);
const saving = ref(false);
const unbinding = ref('');
const error = ref('');
const bindings = ref<OidcBinding[]>([]);
const issuer = ref('');
const subject = ref('');
const loadedFor = ref('');
let request = 0;

function hasControlCharacters(value: string) {
  return Array.from(value).some((character) => {
    const code = character.charCodeAt(0);
    return code <= 0x1f || code === 0x7f;
  });
}

function issuerError() {
  const value = issuer.value.trim();
  if (!value) return '请输入 issuer';
  if (value.length > 512) return 'issuer 不能超过 512 个字符';
  if (hasControlCharacters(value)) return 'issuer 不能包含控制字符';
  try {
    const url = new URL(value);
    if (url.protocol !== 'https:' || !url.hostname || url.username || url.password) {
      return 'issuer 必须是受控 HTTPS 地址';
    }
    if (url.search || url.hash) return 'issuer 不能包含查询参数或片段';
  } catch {
    return 'issuer 必须是有效的 HTTPS 地址';
  }
  return '';
}

function subjectError() {
  const value = subject.value.trim();
  if (!value) return '请输入 subject';
  if (value.length > 255) return 'subject 不能超过 255 个字符';
  if (hasControlCharacters(value)) return 'subject 不能包含控制字符';
  return '';
}

function formatTime(value?: string) {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function load() {
  const current = ++request;
  const id = props.user?.id;
  if (!open.value || !id) {
    loading.value = false;
    return;
  }
  loading.value = true;
  error.value = '';
  loadedFor.value = '';
  try {
    const list = await getUserOidcBindings(id);
    if (current !== request) return;
    bindings.value = list;
    loadedFor.value = id;
  } catch (cause) {
    if (current === request)
      error.value = cause instanceof Error ? cause.message : '企业身份绑定加载失败，请重试';
  } finally {
    if (current === request) loading.value = false;
  }
}

watch([open, () => props.user?.id], () => {
  issuer.value = '';
  subject.value = '';
  void load();
});

async function bind() {
  if (saving.value || loading.value || !props.user || loadedFor.value !== props.user.id) return;
  error.value = '';
  const issuerMessage = issuerError();
  if (issuerMessage) {
    error.value = issuerMessage;
    return;
  }
  const subjectMessage = subjectError();
  if (subjectMessage) {
    error.value = subjectMessage;
    return;
  }
  saving.value = true;
  try {
    await bindUserOidc(props.user.id, {
      issuer: issuer.value.trim(),
      subject: subject.value.trim(),
    });
    issuer.value = '';
    subject.value = '';
    await load();
    emit('saved');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '企业身份绑定失败，请重试';
  } finally {
    saving.value = false;
  }
}

async function unbind(binding: OidcBinding) {
  if (unbinding.value || !props.user || loadedFor.value !== props.user.id) return;
  error.value = '';
  unbinding.value = `${binding.issuer}|${binding.subject}`;
  try {
    await unbindUserOidc(props.user.id, binding.issuer, binding.subject);
    await load();
    emit('saved');
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '解除绑定失败，请重试';
  } finally {
    unbinding.value = '';
  }
}

defineOptions({ name: 'UserOidcBindingDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    :close-on-outside="false"
    :dismissible="!saving && !unbinding"
    :title="`企业身份绑定 · ${user?.username ?? ''}`"
    description="显式把受控 OIDC issuer 与上游 subject 绑定到本地用户；不按邮箱自动合并，也不授予角色。"
    width="720px"
  >
    <div v-if="error" class="oidc-error" role="alert">{{ error }}</div>
    <LxEmptyState v-if="loading" mode="loading" />
    <div v-else-if="loadedFor" class="oidc-panel">
      <section aria-label="已绑定企业身份" class="oidc-section">
        <h3>已绑定企业身份</h3>
        <p>登录时仅按租户、issuer 与 subject 精确匹配当前用户。</p>
        <ul v-if="bindings.length" class="oidc-list">
          <li v-for="binding in bindings" :key="`${binding.issuer}|${binding.subject}`">
            <div class="oidc-list__meta">
              <span class="oidc-list__issuer">{{ binding.issuer }}</span>
              <span class="oidc-list__subject">{{ binding.subject }}</span>
              <span v-if="binding.createdAt" class="oidc-list__time">
                绑定于 {{ formatTime(binding.createdAt) }}
              </span>
            </div>
            <LxButton
              :disabled="unbinding === `${binding.issuer}|${binding.subject}`"
              size="sm"
              variant="ghost"
              @click="unbind(binding)"
              >解绑
            </LxButton>
          </li>
        </ul>
        <p v-else class="oidc-muted">该用户尚未绑定企业身份。</p>
      </section>
      <section aria-label="新增企业身份绑定" class="oidc-section oidc-form">
        <h3>新增绑定</h3>
        <p>issuer 必须与认证服务配置的租户身份源一致；subject 是上游稳定且不可变的用户标识。</p>
        <div class="oidc-field">
          <label for="oidc-issuer">issuer</label>
          <LxInput
            id="oidc-issuer"
            v-model="issuer"
            :disabled="saving"
            autocapitalize="none"
            maxlength="512"
            placeholder="https://idp.example.com"
            spellcheck="false"
          />
        </div>
        <div class="oidc-field">
          <label for="oidc-subject">subject</label>
          <LxInput
            id="oidc-subject"
            v-model="subject"
            :disabled="saving"
            autocapitalize="none"
            maxlength="255"
            placeholder="上游用户唯一标识"
            spellcheck="false"
          />
        </div>
        <div class="oidc-actions">
          <LxButton :loading="saving" variant="primary" @click="bind">绑定企业身份</LxButton>
        </div>
      </section>
    </div>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">关闭</LxButton>
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.oidc-panel {
  display: grid;
  gap: var(--c-s4);
}

.oidc-section {
  display: grid;
  align-content: start;
  gap: var(--c-s3);
}

.oidc-section h3 {
  margin: 0;
  color: var(--c-ink-900);
  font-size: var(--c-text-lg);
}

.oidc-section p,
.oidc-muted {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-md);
  line-height: var(--c-lh-normal);
}

.oidc-list {
  display: grid;
  margin: 0;
  padding: 0;
  gap: var(--c-s2);
  list-style: none;
}

.oidc-list li {
  display: flex;
  padding: var(--c-s3);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-sm);
}

.oidc-list__meta {
  display: grid;
  min-width: 0;
  gap: var(--c-s1);
}

.oidc-list__issuer,
.oidc-list__subject {
  overflow-wrap: anywhere;
  color: var(--c-ink-700);
  font-size: var(--c-text-sm);
}

.oidc-list__subject {
  font-family: var(--c-font-mono);
}

.oidc-list__time {
  color: var(--c-ink-500);
  font-size: var(--c-text-xs);
}

.oidc-form {
  padding-top: var(--c-s4);
  border-top: 1px solid var(--c-line);
}

.oidc-field {
  display: grid;
  gap: var(--c-s2);
}

.oidc-field label {
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  font-weight: 500;
}

.oidc-actions {
  display: flex;
  justify-content: flex-end;
}

.oidc-error {
  margin-bottom: var(--c-s3);
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-danger-bg);
  color: var(--c-danger-fg);
  overflow-wrap: anywhere;
}
</style>
