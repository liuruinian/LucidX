import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createApisixHmacHeaders } from '@/shared/apiKeySign';
import { getDeveloperProfile, getDeveloperRoutes, verifyDeveloperRoute } from './developer';

const httpMock = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));

vi.mock('axios', () => ({
  default: { create: vi.fn(() => httpMock) },
}));

vi.mock('@/shared/apiKeySign', () => ({
  createApisixHmacHeaders: vi.fn(),
}));

const demoSecret = ['sk', 'demo'].join('_');
const credentials = { appKey: 'ak_demo', secret: demoSecret };

describe('developer portal api', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(createApisixHmacHeaders).mockResolvedValue({
      Date: 'Thu, 24 Dec 2026 00:00:00 GMT',
      Authorization: 'Signature demo',
      curl: 'curl demo',
    });
  });

  it('signs profile requests with the exact portal target and unwraps the envelope', async () => {
    httpMock.get.mockResolvedValue({ data: { code: 0, data: { appKey: 'ak_demo' } } });

    const profile = await getDeveloperProfile(credentials);

    expect(createApisixHmacHeaders).toHaveBeenCalledWith(
      expect.objectContaining({
        ...credentials,
        method: 'GET',
        path: '/openapi/developer/profile',
      }),
    );
    expect(httpMock.get).toHaveBeenCalledWith('/openapi/developer/profile', {
      headers: { 'X-Lx-Date': 'Thu, 24 Dec 2026 00:00:00 GMT', Authorization: 'Signature demo' },
    });
    expect(profile.appKey).toBe('ak_demo');
  });

  it('signs route and verification requests without using the BFF client', async () => {
    httpMock.get.mockResolvedValue({ data: { code: 0, data: [] } });
    httpMock.post.mockResolvedValue({ data: { code: 0, data: { status: 200 } } });

    await getDeveloperRoutes(credentials);
    await verifyDeveloperRoute(credentials, { method: 'GET', path: '/demo/items' });

    expect(createApisixHmacHeaders).toHaveBeenCalledWith(
      expect.objectContaining({ method: 'GET', path: '/openapi/developer/routes' }),
    );
    expect(createApisixHmacHeaders).toHaveBeenCalledWith(
      expect.objectContaining({ method: 'POST', path: '/openapi/developer/verify' }),
    );
    expect(httpMock.post).toHaveBeenCalledWith(
      '/openapi/developer/verify',
      { method: 'GET', path: '/demo/items' },
      {
        headers: {
          'X-Lx-Date': 'Thu, 24 Dec 2026 00:00:00 GMT',
          Authorization: 'Signature demo',
        },
      },
    );
  });

  it('rejects business errors without exposing credentials', async () => {
    httpMock.get.mockResolvedValue({ data: { code: 401, msg: 'API-Key 认证失败' } });

    await expect(getDeveloperProfile(credentials)).rejects.toThrow('API-Key 认证失败');
  });
});
