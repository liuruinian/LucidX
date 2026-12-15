import type { LoginRequest, TokenResponse } from '@/types/auth';
import { authClient } from './authClient';

function tokenRequest(parameters: Record<string, string>) {
  return new URLSearchParams(parameters).toString();
}

export async function login(request: LoginRequest): Promise<TokenResponse> {
  const response = await authClient.post<TokenResponse>(
    '/oauth2/token',
    tokenRequest({
      grant_type: 'password',
      tenant_code: request.tenantCode.trim(),
      username: request.username.trim(),
      password: request.password,
      scope: 'openid profile api',
    }),
    { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } },
  );
  return response.data;
}

export async function refresh(refreshToken: string): Promise<TokenResponse> {
  const response = await authClient.post<TokenResponse>(
    '/oauth2/token',
    tokenRequest({
      grant_type: 'refresh_token',
      refresh_token: refreshToken,
    }),
    { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } },
  );
  return response.data;
}

export async function logout(accessToken: string): Promise<void> {
  await authClient.post('/api/auth/logout', null, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
}
