import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { login as loginApi, logout as logoutApi, refresh as refreshApi } from '@/api/auth';
import type { AuthClaims, AuthProfile, LoginRequest, TokenResponse } from '@/types/auth';
import { decodeJwt, isJwtExpired } from '@/utils/jwt';

const STORAGE_KEY = 'lucidx-auth-session';

interface PersistedSession {
  accessToken: string;
  refreshToken: string;
  profile: AuthProfile | null;
}

function readSession(): PersistedSession {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { accessToken: '', refreshToken: '', profile: null };
    const parsed = JSON.parse(raw) as Partial<PersistedSession>;
    return {
      accessToken: typeof parsed.accessToken === 'string' ? parsed.accessToken : '',
      refreshToken: typeof parsed.refreshToken === 'string' ? parsed.refreshToken : '',
      profile: parsed.profile ?? null,
    };
  } catch {
    return { accessToken: '', refreshToken: '', profile: null };
  }
}

function profileFromToken(token: string, username: string): AuthProfile | null {
  const claims = decodeJwt<AuthClaims>(token);
  if (!claims) return null;
  return {
    userId: String(claims.sub),
    username,
    tenantId: String(claims.tenant_id),
    tenantCode: claims.tenant_code,
    isolation: claims.isolation,
    permissions: Array.isArray(claims.permissions) ? claims.permissions : [],
    roles: Array.isArray(claims.roles) ? claims.roles : [],
    sessionVersion: Number(claims.tsv) || 0,
  };
}

export const useAuthStore = defineStore('auth', () => {
  const persisted = readSession();
  const accessToken = ref(persisted.accessToken);
  const refreshToken = ref(persisted.refreshToken);
  const profile = ref<AuthProfile | null>(persisted.profile);
  const actingTenantCode = ref<string | null>(null);

  const permissions = computed(() => profile.value?.permissions ?? []);
  const roles = computed(() => profile.value?.roles ?? []);
  const isAuthenticated = computed(
    () => !!accessToken.value && !isJwtExpired(accessToken.value, 5),
  );

  function persist() {
    const session: PersistedSession = {
      accessToken: accessToken.value,
      refreshToken: refreshToken.value,
      profile: profile.value,
    };
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(session));
    } catch {
      // 存储不可用时保留当前内存会话。
    }
  }

  function applyTokens(tokens: TokenResponse, username: string) {
    accessToken.value = tokens.access_token;
    refreshToken.value = tokens.refresh_token ?? refreshToken.value;
    profile.value = profileFromToken(tokens.access_token, username);
    persist();
  }

  async function login(request: LoginRequest) {
    const tokens = await loginApi(request);
    applyTokens(tokens, request.username.trim());
  }

  async function refresh() {
    if (!refreshToken.value) throw new Error('缺少刷新令牌');
    const tokens = await refreshApi(refreshToken.value);
    applyTokens(tokens, profile.value?.username ?? '');
  }

  async function logout() {
    const token = accessToken.value;
    try {
      if (token) await logoutApi(token);
    } finally {
      clearSession();
    }
  }

  function clearSession() {
    accessToken.value = '';
    refreshToken.value = '';
    profile.value = null;
    actingTenantCode.value = null;
    try {
      window.localStorage.removeItem(STORAGE_KEY);
    } catch {
      // 忽略缓存清理失败，内存状态已经清空。
    }
  }

  function hasPermission(required: string) {
    if (!required) return false;
    if (permissions.value.includes('*')) return true;
    if (permissions.value.includes(required)) return true;
    return permissions.value.some((permission) => {
      if (!permission.endsWith(':*')) return false;
      const prefix = permission.slice(0, -1);
      return required.startsWith(prefix);
    });
  }

  function setActingTenant(tenantCode: string | null) {
    actingTenantCode.value = tenantCode;
  }

  return {
    accessToken,
    refreshToken,
    profile,
    actingTenantCode,
    permissions,
    roles,
    isAuthenticated,
    login,
    refresh,
    logout,
    clearSession,
    hasPermission,
    setActingTenant,
  };
});
