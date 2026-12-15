<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getNavigation } from '@/api/resource';
import LxButton from '@/components/ui/LxButton.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import LxInput from '@/components/ui/LxInput.vue';
import { refreshDynamicRoutes } from '@/router/dynamicRoutes';
import { useAuthStore } from '@/stores/auth';
import { useMenuStore } from '@/stores/menu';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();
const menuStore = useMenuStore();
const loading = ref(false);
const errorMessage = ref('');
const clientSecretConfigured = !!import.meta.env.VITE_AUTH_CLIENT_SECRET;
const form = reactive({
  tenantCode: 'platform',
  username: 'admin',
  password: '',
});

function redirectTarget() {
  const redirect = route.query.redirect;
  return typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')
    ? redirect
    : '/workspace';
}

async function submit() {
  if (loading.value) return;
  if (!form.tenantCode.trim() || !form.username.trim() || !form.password) {
    errorMessage.value = '请完整填写租户编码、用户名和密码';
    return;
  }

  loading.value = true;
  errorMessage.value = '';
  try {
    await authStore.login({
      tenantCode: form.tenantCode,
      username: form.username,
      password: form.password,
    });
    await refreshDynamicRoutes(router, menuStore, getNavigation);
    await router.replace(redirectTarget());
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试';
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <main class="login-view">
    <section class="login-view__brand-panel" aria-label="LucidX 产品介绍">
      <div class="login-view__brand">
        <span class="login-view__brand-mark" aria-hidden="true">
          <svg viewBox="0 0 28 28" fill="none">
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

      <div class="login-view__capabilities">
        <div><LxIcon name="building" :size="18" /><span>租户隔离</span></div>
        <div><LxIcon name="shield" :size="18" /><span>企业权限池</span></div>
        <div><LxIcon name="tree" :size="18" /><span>资源与导航</span></div>
      </div>
    </section>

    <section class="login-view__form-panel">
      <form class="login-card" @submit.prevent="submit">
        <div class="login-card__mobile-brand">
          <span class="login-view__brand-mark" aria-hidden="true">
            <svg viewBox="0 0 28 28" fill="none">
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
        <h1>登录工作台</h1>
        <p class="login-card__description">使用租户编码、用户名和密码继续。</p>

        <label class="login-card__field">
          <span>租户编码</span>
          <LxInput v-model="form.tenantCode" autocomplete="organization" />
        </label>
        <label class="login-card__field">
          <span>用户名</span>
          <LxInput v-model="form.username" autocomplete="username" />
        </label>
        <label class="login-card__field">
          <span>密码</span>
          <LxInput v-model="form.password" type="password" autocomplete="current-password" />
        </label>

        <p v-if="errorMessage" class="login-card__error" role="alert">{{ errorMessage }}</p>
        <p v-if="!clientSecretConfigured" class="login-card__hint">
          尚未配置 VITE_AUTH_CLIENT_SECRET，请复制 .env.example 为 .env.local 后填写。
        </p>

        <LxButton type="submit" variant="primary" block :loading="loading">登录</LxButton>
      </form>
      <p class="login-view__footer">LucidX · 企业级多租户管理平台</p>
    </section>
  </main>
</template>

<style scoped lang="scss">
.login-view {
  display: grid;
  min-height: 100dvh;
  grid-template-columns: minmax(420px, 0.9fr) minmax(520px, 1.1fr);
  background: var(--c-paper);

  &__brand-panel {
    display: flex;
    min-height: 100dvh;
    padding: clamp(32px, 5vw, 72px);
    flex-direction: column;
    background: var(--c-brand-800);
    color: #fff;
  }

  &__brand {
    display: flex;
    align-items: center;
    gap: 12px;
    font-size: 22px;
    font-weight: 600;
    letter-spacing: -0.035em;
  }

  &__brand-mark {
    display: grid;
    width: 34px;
    height: 34px;
    flex: 0 0 34px;
    place-items: center;
    border-radius: 9px;
    background: var(--c-brand-600);
    color: var(--c-on-brand);

    svg {
      width: 25px;
      height: 25px;
    }
  }

  &__statement {
    max-width: 560px;
    margin: auto 0;
    padding: var(--c-s16) 0;

    h2 {
      margin: 0;
      font-size: clamp(30px, 3.2vw, 46px);
      line-height: 1.18;
      font-weight: 500;
      letter-spacing: -0.04em;
    }

    p {
      max-width: 480px;
      margin: var(--c-s5) 0 0;
      color: rgba(255, 255, 255, 0.72);
      font-size: var(--c-text-xl);
      line-height: 1.65;
    }
  }

  &__capabilities {
    display: flex;
    flex-wrap: wrap;
    gap: var(--c-s5);
    color: rgba(255, 255, 255, 0.78);
    font-size: var(--c-text-lg);

    div {
      display: flex;
      align-items: center;
      gap: var(--c-s2);
    }
  }

  &__form-panel {
    display: grid;
    min-height: 100dvh;
    padding: var(--c-s8);
    place-items: center;
    align-content: center;
    background: var(--c-paper);
  }

  &__footer {
    margin: var(--c-s6) 0 0;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}

.login-card {
  display: grid;
  width: min(100%, 392px);
  gap: var(--c-s5);

  &__mobile-brand {
    display: none;
  }

  h1 {
    margin: 0;
    color: var(--c-ink-900);
    font-size: 28px;
    line-height: 1.2;
    font-weight: 600;
    letter-spacing: -0.035em;
  }

  &__description {
    margin: -10px 0 var(--c-s2);
    color: var(--c-ink-600);
    font-size: var(--c-text-lg);
  }

  &__field {
    display: grid;
    gap: var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-md);
    font-weight: 500;
  }

  &__error {
    margin: 0;
    color: var(--c-danger-fg);
    font-size: var(--c-text-md);
  }

  &__hint {
    margin: 0;
    padding: var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-warning-bg);
    color: var(--c-warning-fg);
    font-size: var(--c-text-sm);
    line-height: var(--c-lh-snug);
  }
}

@media (max-width: 960px) {
  .login-view {
    grid-template-columns: 1fr;

    &__brand-panel {
      display: none;
    }

    &__form-panel {
      padding: var(--c-s6);
    }
  }

  .login-card {
    &__mobile-brand {
      display: flex;
      margin-bottom: var(--c-s5);
      align-items: center;
      gap: 10px;
      color: var(--c-ink-900);
      font-size: 20px;
      font-weight: 600;
      letter-spacing: -0.03em;
    }
  }
}

@media (max-width: 520px) {
  .login-view__form-panel {
    padding: var(--c-s5);
  }
}
</style>
