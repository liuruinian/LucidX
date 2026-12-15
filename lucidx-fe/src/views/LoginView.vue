<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getNavigation } from '@/api/resource';
import LxButton from '@/components/ui/LxButton.vue';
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
    <form class="login-card" @submit.prevent="submit">
      <p class="login-card__eyebrow">LucidX</p>
      <h1>登录</h1>
      <p class="login-card__description">使用企业编码、用户名和密码进入工作台。</p>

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
  </main>
</template>

<style scoped lang="scss">
.login-view {
  display: grid;
  min-height: 100vh;
  padding: var(--c-s6);
  place-items: center;
  background: var(--c-canvas);
}

.login-card {
  display: grid;
  width: min(100%, 420px);
  padding: var(--c-s10);
  gap: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-lg);
  background: var(--c-paper);
  box-shadow: var(--c-e2);

  &__eyebrow {
    margin: 0;
    color: var(--c-brand-600);
    font-size: var(--c-text-xs);
    font-weight: 600;
    letter-spacing: 0.08em;
    text-transform: uppercase;
  }

  h1 {
    margin: 0;
    font-size: var(--c-text-2xl);
  }

  &__description {
    margin: 0;
    color: var(--c-ink-600);
    line-height: var(--c-lh-snug);
  }

  &__field {
    display: grid;
    gap: var(--c-s2);
    color: var(--c-ink-700);
    font-size: var(--c-text-sm);
    font-weight: 500;
  }

  &__error {
    margin: 0;
    color: var(--c-danger-fg);
    font-size: var(--c-text-sm);
  }

  &__hint {
    margin: 0;
    padding: var(--c-s2) var(--c-s3);
    border-radius: var(--c-r-sm);
    background: var(--c-warning-bg);
    color: var(--c-warning-fg);
    font-size: var(--c-text-xs);
    line-height: var(--c-lh-snug);
  }
}
</style>
