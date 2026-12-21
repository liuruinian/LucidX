<script lang="ts" setup>
import { computed, onBeforeUnmount, reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { startOidc } from '@/api/auth';
import { BffApiError } from '@/api/authClient';
import { getNavigation } from '@/api/menu';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { refreshDynamicRoutes } from '@/router/dynamicRoutes';
import { useAppearanceStore } from '@/stores/appearance';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';
import { assignLocation } from '@/utils/navigation';

type FieldName = 'tenantCode' | 'username' | 'password';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();
const menuStore = useMenuStore();
const appearance = useAppearanceStore();
const loading = ref(false);
const submitted = ref(false);
const oidcEnabled = import.meta.env.VITE_OIDC_ENABLED === 'true';
const errorMessage = ref(
  route.query.reason === 'oidc' ? '企业登录失败，请检查账号绑定或重新登录' : '',
);
const capsLock = ref(false);
const helpOpen = ref(false);
const cooldown = ref(0);
let cooldownTimer: ReturnType<typeof setInterval> | undefined;

const remembered = authStore.rememberedIdentity;
const developmentIdentity = import.meta.env.DEV
  ? { tenantCode: 'platform', username: 'admin' }
  : null;
const initialIdentity = remembered ?? developmentIdentity;

const form = reactive({
  tenantCode: initialIdentity?.tenantCode ?? '',
  username: initialIdentity?.username ?? '',
  password: '',
  rememberIdentity: remembered !== null,
});

const errors = reactive<Record<FieldName, string>>({
  tenantCode: '',
  username: '',
  password: '',
});

const tenantInput = ref<InstanceType<typeof LxInput> | null>(null);
const usernameInput = ref<InstanceType<typeof LxInput> | null>(null);
const passwordInput = ref<InstanceType<typeof LxInput> | null>(null);
const fieldInputs = {
  tenantCode: tenantInput,
  username: usernameInput,
  password: passwordInput,
};

const themeLabel = computed(() => (appearance.theme === 'light' ? '深色' : '浅色'));
const sessionExpired = route.query.reason === 'expired';
const showDevelopmentHint = import.meta.env.DEV && remembered === null;
const submitLabel = computed(() => {
  if (loading.value) return '正在安全登录…';
  if (cooldown.value > 0) return `请稍后重试（${cooldown.value}s）`;
  return '安全登录';
});

function hasControlCharacters(value: string) {
  return Array.from(value).some((character) => {
    const code = character.charCodeAt(0);
    return code <= 0x1f || code === 0x7f;
  });
}

function redirectTarget() {
  const redirect = route.query.redirect;
  if (typeof redirect !== 'string' || !redirect.startsWith('/') || redirect.startsWith('//')) {
    return '/workspace';
  }
  if (redirect.includes('\\') || hasControlCharacters(redirect)) return '/workspace';
  try {
    const decoded = decodeURIComponent(redirect);
    if (decoded.includes('\\') || hasControlCharacters(decoded)) return '/workspace';
    const target = new URL(redirect, window.location.origin);
    if (target.origin !== window.location.origin) return '/workspace';
    return `${target.pathname}${target.search}${target.hash}`;
  } catch {
    return '/workspace';
  }
}

function validateField(field: FieldName) {
  const value = form[field].trim();
  if (field === 'tenantCode') {
    errors.tenantCode = !value
      ? '请输入租户编码'
      : !/^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$/.test(value)
        ? '租户编码仅支持字母、数字、下划线和短横线'
        : '';
    return !errors.tenantCode;
  }
  if (field === 'username') {
    errors.username = !value ? '请输入用户名' : value.length > 64 ? '用户名不能超过 64 个字符' : '';
    return !errors.username;
  }
  errors.password = !form.password
    ? '请输入密码'
    : form.password.length > 256
      ? '密码长度超出限制'
      : '';
  return !errors.password;
}

function validateOnBlur(field: FieldName) {
  if (submitted.value || form[field].length > 0) validateField(field);
}

function clearFieldError(field: FieldName) {
  errors[field] = '';
  if (errorMessage.value) errorMessage.value = '';
}

function focusFirstInvalid() {
  const firstInvalid = (['tenantCode', 'username', 'password'] as FieldName[]).find(
    (field) => errors[field],
  );
  if (firstInvalid) fieldInputs[firstInvalid].value?.focus();
}

function updateCapsLock(event: KeyboardEvent) {
  capsLock.value = event.getModifierState('CapsLock');
}

function startCooldown(seconds: number) {
  cooldown.value = Math.max(1, seconds);
  if (cooldownTimer) clearInterval(cooldownTimer);
  cooldownTimer = setInterval(() => {
    cooldown.value -= 1;
    if (cooldown.value <= 0 && cooldownTimer) {
      clearInterval(cooldownTimer);
      cooldownTimer = undefined;
    }
  }, 1000);
}

function messageForError(error: unknown) {
  if (error instanceof BffApiError) {
    if (error.status === 429) startCooldown(error.retryAfter ?? 30);
    return error.message;
  }
  if (error instanceof Error) return error.message;
  return '登录失败，请稍后重试';
}

async function enterpriseLogin() {
  if (loading.value) return;
  if (!validateField('tenantCode')) {
    tenantInput.value?.focus();
    return;
  }
  loading.value = true;
  errorMessage.value = '';
  try {
    assignLocation(await startOidc(form.tenantCode.trim()));
  } catch (error) {
    errorMessage.value = messageForError(error);
    loading.value = false;
  }
}

async function submit() {
  if (loading.value || cooldown.value > 0) return;
  errorMessage.value = '';
  submitted.value = true;
  const valid = (['tenantCode', 'username', 'password'] as FieldName[])
    .map(validateField)
    .every(Boolean);
  if (!valid) {
    focusFirstInvalid();
    return;
  }

  loading.value = true;
  let authenticated = false;
  try {
    await authStore.login({
      tenantCode: form.tenantCode.trim(),
      username: form.username.trim(),
      password: form.password,
      rememberIdentity: form.rememberIdentity,
    });
    authenticated = true;
    form.password = '';
    await refreshDynamicRoutes(router, menuStore, getNavigation);
    await router.replace(redirectTarget());
  } catch (error) {
    errorMessage.value = authenticated
      ? '登录成功，但工作台加载失败，请刷新页面后重试'
      : messageForError(error);
  } finally {
    loading.value = false;
  }
}

onBeforeUnmount(() => {
  if (cooldownTimer) clearInterval(cooldownTimer);
});
</script>

<template>
  <main class="login-view">
    <section aria-label="LucidX 产品介绍" class="login-view__brand-panel">
      <div class="login-view__brand">
        <span aria-hidden="true" class="login-view__brand-mark">
          <svg fill="none" viewBox="0 0 28 28">
            <path d="M14 3.5a10.5 10.5 0 1 0 10.5 10.5H14V3.5Z" fill="currentColor" />
            <path
              d="M17.5 3.8A10.5 10.5 0 0 1 24.2 10.5H17.5V3.8Z"
              fill="currentColor"
              opacity=".58"
            />
          </svg>
        </span>
        <span>LucidX</span>
      </div>

      <div class="login-view__statement">
        <h2>把复杂的租户、身份与权限，收进一张清晰的工作台。</h2>
        <p>为多租户 SaaS 服务提供统一的管理入口与可审计的权限体系。</p>
      </div>

      <div aria-hidden="true" class="boundary-map">
        <div class="boundary-map__frame">
          <span class="boundary-map__label">tenant</span>
          <div class="boundary-map__branch">
            <span class="boundary-map__node">role</span>
            <span class="boundary-map__line" />
            <span class="boundary-map__node boundary-map__node--strong">resource</span>
          </div>
          <div class="boundary-map__leaves">
            <span>menu</span>
            <span>button</span>
            <span>api</span>
          </div>
        </div>
        <span class="boundary-map__caption">isolated by design</span>
      </div>

      <dl class="login-view__capabilities">
        <div>
          <dt>租户隔离</dt>
          <dd>数据边界按租户生效，身份与权限快照统一校验。</dd>
        </div>
        <div>
          <dt>产品包权限池</dt>
          <dd>菜单、按钮与接口资源进入同一棵授权树。</dd>
        </div>
        <div>
          <dt>资源授权与审计</dt>
          <dd>角色变更可预览，关键认证事件全程留痕。</dd>
        </div>
      </dl>

      <div class="login-view__brand-footer">
        <span aria-hidden="true" class="login-view__status-dot" />
        <span>多租户边界 · 默认隔离</span>
      </div>
    </section>

    <section aria-labelledby="login-title" class="login-view__sheet">
      <header class="login-view__toolbar">
        <div class="login-view__mobile-brand">
          <span aria-hidden="true" class="login-view__brand-mark">
            <svg fill="none" viewBox="0 0 28 28">
              <path d="M14 3.5a10.5 10.5 0 1 0 10.5 10.5H14V3.5Z" fill="currentColor" />
              <path
                d="M17.5 3.8A10.5 10.5 0 0 1 24.2 10.5H17.5V3.8Z"
                fill="currentColor"
                opacity=".58"
              />
            </svg>
          </span>
          <span>LucidX</span>
        </div>
        <div class="login-view__toolbar-actions">
          <span class="login-view__secure-state">
            <LxIcon :size="15" name="shield" />
            BFF 安全会话
          </span>
          <button
            :aria-label="`切换到${themeLabel}主题`"
            class="login-view__theme-toggle"
            type="button"
            @click="appearance.toggleTheme"
          >
            <LxIcon :name="appearance.theme === 'light' ? 'moon' : 'sun'" :size="16" />
            <span>{{ themeLabel }}</span>
          </button>
        </div>
      </header>

      <div class="login-view__content">
        <div class="login-view__heading">
          <h1 id="login-title">登录工作台</h1>
          <p>使用租户编码、用户名和密码继续。</p>
        </div>

        <p v-if="sessionExpired" class="login-view__notice" role="status">
          登录状态已失效，请重新登录以继续。
        </p>

        <form class="login-form" novalidate @submit.prevent="submit">
          <div :class="{ 'is-invalid': errors.tenantCode }" class="login-form__field">
            <label for="tenant-code">租户编码</label>
            <LxInput
              id="tenant-code"
              ref="tenantInput"
              v-model="form.tenantCode"
              :aria-describedby="errors.tenantCode ? 'tenant-code-error' : undefined"
              :disabled="loading"
              :invalid="!!errors.tenantCode"
              autocapitalize="none"
              autocomplete="organization"
              maxlength="64"
              name="tenantCode"
              placeholder="例如 platform"
              spellcheck="false"
              @blur="validateOnBlur('tenantCode')"
              @input="clearFieldError('tenantCode')"
            />
            <p v-if="errors.tenantCode" id="tenant-code-error" class="login-form__field-error">
              {{ errors.tenantCode }}
            </p>
          </div>

          <div :class="{ 'is-invalid': errors.username }" class="login-form__field">
            <label for="username">用户名</label>
            <LxInput
              id="username"
              ref="usernameInput"
              v-model="form.username"
              :aria-describedby="errors.username ? 'username-error' : undefined"
              :disabled="loading"
              :invalid="!!errors.username"
              autocapitalize="none"
              autocomplete="username"
              maxlength="64"
              name="username"
              placeholder="请输入用户名"
              spellcheck="false"
              @blur="validateOnBlur('username')"
              @input="clearFieldError('username')"
            />
            <p v-if="errors.username" id="username-error" class="login-form__field-error">
              {{ errors.username }}
            </p>
          </div>

          <div :class="{ 'is-invalid': errors.password }" class="login-form__field">
            <label for="password">密码</label>
            <LxInput
              id="password"
              ref="passwordInput"
              v-model="form.password"
              :aria-describedby="
                errors.password ? 'password-error' : capsLock ? 'caps-lock-hint' : undefined
              "
              :disabled="loading"
              :invalid="!!errors.password"
              autocomplete="current-password"
              maxlength="256"
              name="password"
              placeholder="请输入密码"
              type="password"
              @blur="validateOnBlur('password')"
              @input="clearFieldError('password')"
              @keydown="updateCapsLock"
              @keyup="updateCapsLock"
            />
            <p v-if="errors.password" id="password-error" class="login-form__field-error">
              {{ errors.password }}
            </p>
            <p v-else-if="capsLock" id="caps-lock-hint" class="login-form__hint" role="status">
              Caps Lock 已开启
            </p>
          </div>

          <div class="login-form__options">
            <label class="login-form__remember">
              <input v-model="form.rememberIdentity" :disabled="loading" type="checkbox" />
              <span>记住租户和用户名</span>
            </label>
            <button class="login-form__help" type="button" @click="helpOpen = true">
              无法登录？
            </button>
          </div>

          <p v-if="errorMessage" class="login-form__error" role="alert">{{ errorMessage }}</p>

          <LxButton
            :aria-label="submitLabel"
            :disabled="loading || cooldown > 0"
            block
            size="lg"
            type="submit"
            variant="primary"
          >
            <span v-if="loading" aria-hidden="true" class="login-form__spinner" />
            <span>{{ submitLabel }}</span>
          </LxButton>
          <LxButton
            v-if="oidcEnabled"
            :disabled="loading"
            block
            type="button"
            @click="enterpriseLogin"
          >
            企业单点登录
          </LxButton>
        </form>

        <p v-if="showDevelopmentHint" class="login-form__development-hint">
          开发环境已填充 platform / admin，仅用于本地联调。
        </p>
      </div>

      <footer class="login-view__footer">
        <span>LucidX · 企业级多租户管理平台</span>
        <span class="login-view__footer-meta">安全登录 · 权限隔离 · 全程审计</span>
      </footer>
    </section>

    <LxDialog
      v-model:open="helpOpen"
      description="请联系你所在租户的管理员协助处理。"
      title="无法登录？"
      width="460px"
    >
      <div class="login-help">
        <p>联系时请提供以下信息，方便管理员快速定位：</p>
        <ul>
          <li>租户编码</li>
          <li>用户名</li>
          <li>发生时间与页面提示</li>
        </ul>
        <p class="login-help__warning">不要向任何人提供密码或验证码。</p>
      </div>
      <template #footer>
        <LxButton variant="primary" @click="helpOpen = false">知道了</LxButton>
      </template>
    </LxDialog>
  </main>
</template>

<style lang="scss" scoped>
.login-view {
  display: grid;
  min-height: 100dvh;
  grid-template-columns: minmax(360px, 0.82fr) minmax(560px, 1.18fr);
  gap: var(--c-s3);
  padding: var(--c-s3);
  background: var(--c-canvas);

  &__brand-panel {
    display: flex;
    min-width: 0;
    padding: clamp(var(--c-s8), 4vw, 64px);
    flex-direction: column;
    border-radius: var(--c-r-sheet);
    background: var(--c-brand-800);
    color: var(--c-on-brand);
  }

  &__brand,
  &__mobile-brand {
    display: flex;
    align-items: center;
    gap: var(--c-s3);
    font-size: var(--c-text-2xl);
    font-weight: 600;
    letter-spacing: -0.035em;
  }

  &__brand-mark {
    display: grid;
    width: 36px;
    height: 36px;
    flex: 0 0 36px;
    place-items: center;
    border: 1px solid color-mix(in srgb, var(--c-on-brand) 24%, transparent);
    border-radius: var(--c-r-md);
    background: color-mix(in srgb, var(--c-on-brand) 10%, transparent);

    svg {
      width: 26px;
      height: 26px;
    }
  }

  &__statement {
    max-width: 520px;
    margin-top: clamp(var(--c-s10), 8vh, 96px);

    h2 {
      margin: 0;
      font-size: calc(var(--c-text-3xl) * 1.35);
      line-height: 1.18;
      font-weight: 500;
      letter-spacing: -0.04em;
      text-wrap: balance;
    }

    p {
      max-width: 460px;
      margin: var(--c-s5) 0 0;
      color: color-mix(in srgb, var(--c-on-brand) 76%, transparent);
      font-size: var(--c-text-xl);
      line-height: 1.65;
    }
  }

  &__capabilities {
    display: grid;
    margin: var(--c-s8) 0 0;
    border-top: 1px solid color-mix(in srgb, var(--c-on-brand) 22%, transparent);

    div {
      display: grid;
      padding: var(--c-s4) 0;
      grid-template-columns: 128px minmax(0, 1fr);
      gap: var(--c-s4);
      border-bottom: 1px solid color-mix(in srgb, var(--c-on-brand) 16%, transparent);
    }

    dt {
      font-size: var(--c-text-lg);
      font-weight: 600;
    }

    dd {
      margin: 0;
      color: color-mix(in srgb, var(--c-on-brand) 74%, transparent);
      font-size: var(--c-text-md);
      line-height: 1.55;
    }
  }

  &__brand-footer {
    display: flex;
    margin-top: auto;
    padding-top: var(--c-s8);
    align-items: center;
    gap: var(--c-s2);
    color: color-mix(in srgb, var(--c-on-brand) 72%, transparent);
    font-size: var(--c-text-sm);
  }

  &__status-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: currentColor;
  }

  &__sheet {
    display: flex;
    min-width: 0;
    min-height: calc(100dvh - var(--c-s6));
    flex-direction: column;
    overflow: hidden;
    border: 1px solid var(--c-sheet-border);
    border-radius: var(--c-r-sheet);
    background: var(--c-paper);
    box-shadow: var(--c-e1);
  }

  &__toolbar {
    display: flex;
    min-height: 64px;
    padding: 0 clamp(var(--c-s5), 3vw, 40px);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
    background: var(--c-frame);
  }

  &__mobile-brand {
    display: none;
    color: var(--c-ink-900);
  }

  &__toolbar-actions {
    display: flex;
    align-items: center;
    gap: var(--c-s4);
  }

  &__secure-state {
    display: inline-flex;
    align-items: center;
    gap: var(--c-s2);
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
  }

  &__theme-toggle {
    display: inline-flex;
    min-height: 36px;
    padding: 0 var(--c-s3);
    align-items: center;
    gap: var(--c-s2);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-sm);
    background: var(--c-paper);
    color: var(--c-ink-700);
    font-size: var(--c-text-sm);
    cursor: pointer;
    transition:
      background-color var(--c-dur-fast) var(--c-ease),
      border-color var(--c-dur-fast) var(--c-ease);

    &:hover {
      border-color: var(--c-line-strong);
      background: var(--c-hover);
    }
  }

  &__content {
    width: min(100%, 420px);
    margin: auto;
    padding: clamp(var(--c-s8), 6vh, 72px) var(--c-s8) var(--c-s6);
  }

  &__heading {
    margin-bottom: var(--c-s8);

    h1 {
      margin: 0;
      color: var(--c-ink-900);
      font-size: calc(var(--c-text-3xl) + 4px);
      line-height: 1.2;
      font-weight: 600;
      letter-spacing: -0.04em;
    }

    p {
      margin: var(--c-s3) 0 0;
      color: var(--c-ink-600);
      font-size: var(--c-text-xl);
    }
  }

  &__notice {
    margin: 0 0 var(--c-s5);
    padding: var(--c-s3) var(--c-s4);
    border: 1px solid color-mix(in srgb, var(--c-info-fg) 30%, transparent);
    border-radius: var(--c-r-sm);
    background: var(--c-info-bg);
    color: var(--c-info-fg);
    font-size: var(--c-text-md);
    line-height: 1.5;
  }

  &__footer {
    display: flex;
    padding: var(--c-s4) clamp(var(--c-s5), 3vw, 40px);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    border-top: 1px solid var(--c-line);
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }

  &__footer-meta {
    color: var(--c-ink-400);
  }
}

.boundary-map {
  position: relative;
  display: grid;
  min-height: 208px;
  margin-top: var(--c-s8);
  place-items: center;
  overflow: hidden;
  border: 1px solid color-mix(in srgb, var(--c-on-brand) 18%, transparent);
  border-radius: var(--c-r-md);
  background: color-mix(in srgb, var(--c-on-brand) 4%, transparent);

  &__frame {
    position: relative;
    display: grid;
    width: min(76%, 360px);
    padding: var(--c-s4);
    gap: var(--c-s4);
    border: 1px solid color-mix(in srgb, var(--c-on-brand) 48%, transparent);
    border-radius: var(--c-r-sm);
    background: color-mix(in srgb, var(--c-on-brand) 8%, transparent);
  }

  &__label {
    position: absolute;
    top: -9px;
    left: var(--c-s3);
    padding: 0 var(--c-s2);
    background: var(--c-brand-800);
    color: color-mix(in srgb, var(--c-on-brand) 82%, transparent);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-xs);
    letter-spacing: 0.08em;
  }

  &__branch {
    display: flex;
    align-items: center;
    gap: var(--c-s2);
  }

  &__node {
    display: inline-flex;
    min-height: 30px;
    padding: 0 var(--c-s3);
    align-items: center;
    border: 1px solid color-mix(in srgb, var(--c-on-brand) 30%, transparent);
    border-radius: var(--c-r-xs);
    color: color-mix(in srgb, var(--c-on-brand) 78%, transparent);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-xs);

    &--strong {
      border-color: color-mix(in srgb, var(--c-on-brand) 62%, transparent);
      background: color-mix(in srgb, var(--c-on-brand) 12%, transparent);
      color: var(--c-on-brand);
    }
  }

  &__line {
    height: 1px;
    flex: 1;
    background: color-mix(in srgb, var(--c-on-brand) 36%, transparent);
  }

  &__leaves {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: var(--c-s2);

    span {
      padding: var(--c-s2) var(--c-s1);
      border: 1px dashed color-mix(in srgb, var(--c-on-brand) 26%, transparent);
      border-radius: var(--c-r-xs);
      color: color-mix(in srgb, var(--c-on-brand) 68%, transparent);
      font-family: var(--c-font-mono);
      font-size: var(--c-text-xs);
      text-align: center;
    }
  }

  &__caption {
    position: absolute;
    right: var(--c-s3);
    bottom: var(--c-s2);
    color: color-mix(in srgb, var(--c-on-brand) 52%, transparent);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-xs);
  }
}

.login-form {
  display: grid;
  gap: var(--c-s5);

  &__field {
    display: grid;
    gap: var(--c-s2);

    label {
      color: var(--c-ink-700);
      font-size: var(--c-text-lg);
      font-weight: 500;
    }

    :deep(.lx-input__control) {
      height: 48px;
      padding-left: var(--c-s4);
      font-size: var(--c-text-xl);
    }

    :deep(.lx-input__action) {
      min-width: 44px;
      height: 40px;
      font-size: var(--c-text-md);
    }
  }

  &__field-error,
  &__hint {
    margin: 0;
    font-size: var(--c-text-md);
    line-height: 1.45;
  }

  &__field-error {
    color: var(--c-danger-fg);
  }

  &__hint {
    color: var(--c-warning-fg);
  }

  &__options {
    display: flex;
    min-height: 44px;
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
  }

  &__remember {
    display: inline-flex;
    min-height: 44px;
    align-items: center;
    gap: var(--c-s2);
    color: var(--c-ink-600);
    font-size: var(--c-text-md);
    cursor: pointer;

    input {
      width: 16px;
      height: 16px;
      margin: 0;
      accent-color: var(--c-brand-600);
    }
  }

  &__help {
    min-height: 44px;
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--c-brand-600);
    font-size: var(--c-text-md);
    cursor: pointer;

    &:hover {
      color: var(--c-brand-700);
      text-decoration: underline;
      text-underline-offset: 3px;
    }
  }

  &__error {
    margin: 0;
    padding: var(--c-s3) var(--c-s4);
    border: 1px solid color-mix(in srgb, var(--c-danger-fg) 28%, transparent);
    border-radius: var(--c-r-sm);
    background: var(--c-danger-bg);
    color: var(--c-danger-fg);
    font-size: var(--c-text-md);
    line-height: 1.5;
  }

  &__development-hint {
    margin: var(--c-s5) 0 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
    text-align: center;
  }

  :deep(.lx-button--lg) {
    height: 48px;
    font-size: var(--c-text-xl);
  }

  &__spinner {
    width: 15px;
    height: 15px;
    border: 2px solid currentColor;
    border-right-color: transparent;
    border-radius: 50%;
    animation: login-spin 0.7s linear infinite;
  }
}

.login-help {
  color: var(--c-ink-700);
  font-size: var(--c-text-lg);
  line-height: 1.65;

  p {
    margin: 0 0 var(--c-s3);
  }

  ul {
    margin: 0 0 var(--c-s4);
    padding-left: var(--c-s5);
  }

  &__warning {
    color: var(--c-danger-fg);
    font-weight: 500;
  }
}

@keyframes login-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (min-width: 961px) and (max-height: 900px) {
  .login-view {
    &__brand-panel {
      padding: var(--c-s8);
    }

    &__statement {
      margin-top: var(--c-s8);

      h2 {
        font-size: calc(var(--c-text-3xl) * 1.2);
      }

      p {
        margin-top: var(--c-s4);
      }
    }

    &__capabilities {
      margin-top: var(--c-s6);

      div {
        padding: var(--c-s3) 0;
      }
    }

    &__brand-footer {
      padding-top: var(--c-s6);
    }

    &__content {
      padding-top: var(--c-s8);
      padding-bottom: var(--c-s5);
    }
  }

  .boundary-map {
    min-height: 168px;
    margin-top: var(--c-s6);
  }
}

@media (min-width: 961px) and (max-height: 780px) {
  .login-view {
    &__brand-panel {
      padding: var(--c-s6);
    }

    &__statement {
      margin-top: var(--c-s6);

      h2 {
        font-size: var(--c-text-3xl);
      }
    }

    &__capabilities {
      margin-top: var(--c-s5);

      div {
        padding: var(--c-s2) 0;
      }
    }

    &__brand-footer {
      display: none;
    }

    &__content {
      padding-top: var(--c-s6);
      padding-bottom: var(--c-s4);
    }

    &__heading {
      margin-bottom: var(--c-s6);
    }
  }

  .boundary-map {
    min-height: 136px;
    margin-top: var(--c-s5);
  }

  .login-form {
    gap: var(--c-s4);
  }
}

@media (max-width: 1100px) {
  .login-view {
    grid-template-columns: minmax(320px, 0.72fr) minmax(520px, 1.28fr);

    &__brand-panel {
      padding: var(--c-s8);
    }

    &__statement h2 {
      font-size: calc(var(--c-text-3xl) * 1.15);
    }

    &__capabilities div {
      grid-template-columns: 1fr;
      gap: var(--c-s1);
    }
  }
}

@media (max-width: 960px) {
  .login-view {
    grid-template-columns: 1fr;

    &__brand-panel {
      display: none;
    }

    &__sheet {
      min-height: calc(100dvh - var(--c-s6));
    }

    &__mobile-brand {
      display: flex;
      font-size: var(--c-text-xl);
    }

    &__secure-state {
      display: none;
    }
  }
}

@media (max-width: 520px) {
  .login-view {
    display: block;
    min-height: 100dvh;
    padding: 0;

    &__sheet {
      min-height: 100dvh;
      border: 0;
      border-radius: 0;
    }

    &__toolbar {
      min-height: 60px;
      padding: 0 var(--c-s5);
    }

    &__theme-toggle {
      width: 40px;
      min-height: 40px;
      padding: 0;
      justify-content: center;

      span {
        display: none;
      }
    }

    &__content {
      padding: var(--c-s10) var(--c-s5) var(--c-s8);
    }

    &__heading {
      margin-bottom: var(--c-s6);
    }

    &__footer {
      padding: var(--c-s4) var(--c-s5);
      justify-content: center;
      text-align: center;
    }

    &__footer-meta {
      display: none;
    }
  }
}

@media (prefers-reduced-motion: reduce) {
  .login-form__spinner {
    animation: none;
  }
}
</style>
