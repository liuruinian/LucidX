import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import {
  getCsrf as getCsrfApi,
  getSession,
  login as loginApi,
  logout as logoutApi,
  refresh as refreshApi,
} from '@/api/auth';
import type { AuthProfile, LoginRequest, SessionResponse } from '@/types/auth';

const IDENTITY_KEY = 'lucidx-login-identity';

interface RememberedIdentity {
  tenantCode: string;
  username: string;
}

function readRememberedIdentity(): RememberedIdentity | null {
  try {
    const raw = window.localStorage.getItem(IDENTITY_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<RememberedIdentity>;
    if (typeof parsed.tenantCode !== 'string' || typeof parsed.username !== 'string') return null;
    return { tenantCode: parsed.tenantCode, username: parsed.username };
  } catch {
    return null;
  }
}

function normalizeProfile(profile: AuthProfile): AuthProfile {
  return {
    ...profile,
    userId: String(profile.userId),
    tenantId: String(profile.tenantId),
    permissions: Array.isArray(profile.permissions) ? profile.permissions : [],
    roles: Array.isArray(profile.roles) ? profile.roles : [],
    sessionVersion: String(profile.sessionVersion ?? '0'),
  };
}

export const useAuthStore = defineStore('auth', () => {
  const profile = ref<AuthProfile | null>(null);
  const csrfToken = ref('');
  const actingTenantCode = ref<string | null>(null);
  const rememberedIdentity = ref<RememberedIdentity | null>(readRememberedIdentity());
  let restorePromise: Promise<boolean> | null = null;

  const permissions = computed(() => profile.value?.permissions ?? []);
  const roles = computed(() => profile.value?.roles ?? []);
  const isAuthenticated = computed(() => profile.value !== null);

  function applySession(session: SessionResponse) {
    profile.value = normalizeProfile(session.profile);
    csrfToken.value = session.csrfToken;
  }

  function rememberIdentity(request: LoginRequest) {
    const identity = {
      tenantCode: request.tenantCode.trim(),
      username: request.username.trim(),
    };
    if (request.rememberIdentity) {
      rememberedIdentity.value = identity;
      try {
        window.localStorage.setItem(IDENTITY_KEY, JSON.stringify(identity));
      } catch {
        // 存储不可用时保留当前内存状态。
      }
      return;
    }
    rememberedIdentity.value = null;
    try {
      window.localStorage.removeItem(IDENTITY_KEY);
    } catch {
      // 存储不可用时保留当前内存状态。
    }
  }

  async function login(request: LoginRequest) {
    const csrf = await getCsrfApi();
    const session = await loginApi(request, csrf.csrfToken);
    applySession(session);
    rememberIdentity(request);
  }

  function restoreSession(): Promise<boolean> {
    if (profile.value) return Promise.resolve(true);
    if (!restorePromise) {
      restorePromise = getSession()
        .then((session) => {
          applySession(session);
          return true;
        })
        .catch(() => {
          clearSession();
          return false;
        });
    }
    return restorePromise;
  }

  async function reloadSession() {
    const previous = csrfToken.value;
    if (!previous) {
      return;
    }

    const current = await getSession();
    if (csrfToken.value === previous) {
      applySession(current);
    }
  }

  async function refresh() {
    if (!csrfToken.value) throw new Error('缺少 CSRF Token');
    const session = await refreshApi(csrfToken.value);
    applySession(session);
  }

  async function logout() {
    try {
      if (csrfToken.value) await logoutApi(csrfToken.value);
    } finally {
      clearSession();
    }
  }

  function clearSession() {
    profile.value = null;
    csrfToken.value = '';
    actingTenantCode.value = null;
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
    profile,
    csrfToken,
    actingTenantCode,
    rememberedIdentity,
    permissions,
    roles,
    isAuthenticated,
    login,
    restoreSession,
    reloadSession,
    refresh,
    logout,
    clearSession,
    hasPermission,
    setActingTenant,
  };
});
