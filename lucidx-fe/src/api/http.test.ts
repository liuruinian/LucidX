import { AxiosError } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { configureHttp, http, resetHttpStateForTests } from './http';

function unauthorized(config: unknown) {
  return new AxiosError('expired', 'ERR_BAD_REQUEST', config as never, null, {
    status: 401,
    data: { code: 401, msg: '凭证已失效' },
    statusText: 'Unauthorized',
    headers: {},
    config: config as never,
  });
}

describe('http interceptors', () => {
  beforeEach(() => {
    resetHttpStateForTests();
  });

  it('refreshes once for three concurrent 401 responses and retries all requests', async () => {
    let token = 'old-token';
    const refresh = vi.fn(async () => {
      token = 'new-token';
    });
    const clearSession = vi.fn();
    configureHttp({
      getAccessToken: () => token,
      getRefreshToken: () => 'refresh-token',
      refresh,
      clearSession,
    });

    http.defaults.adapter = async (config) => {
      if (config.headers.Authorization === 'Bearer old-token') throw unauthorized(config);
      return {
        data: { code: 0, msg: '成功', data: config.url },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };

    const results = await Promise.all([http.get('/one'), http.get('/two'), http.get('/three')]);

    expect(refresh).toHaveBeenCalledTimes(1);
    expect(clearSession).not.toHaveBeenCalled();
    expect(results).toEqual(['/one', '/two', '/three']);
  });

  it('rejects non-zero R envelopes as ApiError', async () => {
    configureHttp({
      getAccessToken: () => '',
      getRefreshToken: () => '',
      refresh: vi.fn(),
      clearSession: vi.fn(),
    });
    http.defaults.adapter = async (config) => ({
      data: { code: 1003, msg: '数据冲突', traceId: 'trace-1' },
      status: 200,
      statusText: 'OK',
      headers: {},
      config,
    });

    await expect(http.get('/conflict')).rejects.toMatchObject({
      name: 'ApiError',
      code: 1003,
      message: '数据冲突',
      traceId: 'trace-1',
    });
  });

  it('routes 403 responses to the forbidden handler', async () => {
    const onForbidden = vi.fn();
    configureHttp(
      {
        getAccessToken: () => '',
        getRefreshToken: () => '',
        refresh: vi.fn(),
        clearSession: vi.fn(),
      },
      { onForbidden },
    );
    http.defaults.adapter = async (config) => {
      throw new AxiosError('forbidden', 'ERR_BAD_REQUEST', config, null, {
        status: 403,
        data: { code: 403, msg: '无访问权限' },
        statusText: 'Forbidden',
        headers: {},
        config,
      });
    };

    await expect(http.get('/forbidden')).rejects.toBeDefined();
    expect(onForbidden).toHaveBeenCalledWith('无访问权限');
  });

  it('clears the session when refresh fails', async () => {
    const clearSession = vi.fn();
    const onUnauthorized = vi.fn();
    configureHttp(
      {
        getAccessToken: () => 'old-token',
        getRefreshToken: () => 'refresh-token',
        refresh: vi.fn(async () => {
          throw new Error('refresh failed');
        }),
        clearSession,
      },
      { onUnauthorized },
    );
    http.defaults.adapter = async (config) => {
      throw unauthorized(config);
    };

    await expect(http.get('/one')).rejects.toBeDefined();
    expect(clearSession).toHaveBeenCalledTimes(1);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });
});
