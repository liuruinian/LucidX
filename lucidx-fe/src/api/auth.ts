import type { CsrfResponse, LoginRequest, SessionResponse } from '@/types/auth';
import { authClient } from './authClient';

const CSRF_HEADER = 'X-CSRF-Token';

export async function getCsrf(): Promise<CsrfResponse> {
  return authClient.get('/auth/csrf');
}

export async function login(request: LoginRequest, csrfToken: string): Promise<SessionResponse> {
  return authClient.post('/auth/login', request, {
    headers: { [CSRF_HEADER]: csrfToken },
  });
}

export async function startOidc(tenantCode: string): Promise<string> {
  const { csrfToken } = await getCsrf();
  return authClient.post(
    '/auth/oidc/start',
    { tenantCode },
    { headers: { [CSRF_HEADER]: csrfToken } },
  );
}

export async function getSession(): Promise<SessionResponse> {
  return authClient.get('/auth/session');
}

export async function refresh(csrfToken: string): Promise<SessionResponse> {
  return authClient.post('/auth/refresh', null, {
    headers: { [CSRF_HEADER]: csrfToken },
  });
}

export async function logout(csrfToken: string): Promise<void> {
  await authClient.post('/auth/logout', null, {
    headers: { [CSRF_HEADER]: csrfToken },
  });
}
