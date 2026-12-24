import { computed, ref } from 'vue';
import { getDeveloperProfile, getDeveloperRoutes, verifyDeveloperRoute } from '@/api/developer';
import type { DeveloperProfile, DeveloperRoute, DeveloperVerifyResult } from '@/types/saas';

export function useDeveloperPortal() {
  const appKey = ref('');
  const secret = ref('');
  const profile = ref<DeveloperProfile | null>(null);
  const routes = ref<DeveloperRoute[]>([]);
  const verification = ref<DeveloperVerifyResult | null>(null);
  const loading = ref(false);
  const verifying = ref(false);
  const error = ref('');
  const connected = computed(() => profile.value !== null);

  async function connect() {
    if (loading.value) return;
    error.value = '';
    const credentials = { appKey: appKey.value.trim(), secret: secret.value.trim() };
    if (!credentials.appKey || !credentials.secret) {
      error.value = '请输入 AppKey 和 Secret';
      return;
    }
    loading.value = true;
    try {
      const [loadedProfile, loadedRoutes] = await Promise.all([
        getDeveloperProfile(credentials),
        getDeveloperRoutes(credentials),
      ]);
      profile.value = loadedProfile;
      routes.value = loadedRoutes;
    } catch (cause) {
      disconnect();
      error.value = cause instanceof Error ? cause.message : '连接失败，请重试';
    } finally {
      loading.value = false;
    }
  }

  async function verify(route: DeveloperRoute) {
    if (verifying.value || !secret.value) return;
    verifying.value = true;
    error.value = '';
    verification.value = null;
    try {
      verification.value = await verifyDeveloperRoute(
        { appKey: appKey.value.trim(), secret: secret.value.trim() },
        { method: route.httpMethod, path: route.uri },
      );
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '调用验证失败';
    } finally {
      verifying.value = false;
    }
  }

  function disconnect() {
    appKey.value = '';
    secret.value = '';
    profile.value = null;
    routes.value = [];
    verification.value = null;
  }

  return {
    appKey,
    secret,
    profile,
    routes,
    verification,
    loading,
    verifying,
    error,
    connected,
    connect,
    verify,
    disconnect,
  };
}
