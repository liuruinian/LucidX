import { AxiosError } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { configureHttp, http, resetHttpStateForTests } from './http';

function unauthorized(config: unknown, sessionExpired = false) {
  return new AxiosError('expired', 'ERR_BAD_REQUEST', config as never, null, {
    status: 401,
    data: { code: 401, msg: '凭证已失效' },
    statusText: 'Unauthorized',
    headers: sessionExpired ? { 'x-lx-session-expired': 'true' } : {},
    config: config as never,
  });
}

function adapter(overrides: Partial<Parameters<typeof configureHttp>[0]> = {}) {
  return {
    getCsrfToken: () => 'csrf-token',
    reloadSession: vi.fn(async () => undefined),
    refresh: vi.fn(async () => undefined),
    clearSession: vi.fn(),
    ...overrides,
  };
}

describe('http interceptors', () => {
  beforeEach(() => {
    resetHttpStateForTests();
  });

  it('refreshes once for three concurrent 401 responses and retries all requests', async () => {
    const refresh = vi.fn(async () => undefined);
    const clearSession = vi.fn();
    configureHttp(adapter({ refresh, clearSession }));

    let firstAttempt = true;
    http.defaults.adapter = async (config) => {
      if (firstAttempt) {
        firstAttempt = false;
        throw unauthorized(config);
      }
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

  it('reloads the new session once after concurrent automatic rotations without replaying requests', async () => {
    const reloadSession = vi.fn(async () => undefined);
    const calls: string[] = [];
    configureHttp(adapter({ reloadSession }));
    http.defaults.adapter = async (config) => {
      calls.push(config.url ?? '');
      return {
        data: { code: 0, msg: '成功', data: true },
        status: 200,
        statusText: 'OK',
        headers: { 'x-lx-session-rotated': 'true' },
        config,
      };
    };

    await Promise.all([http.get('/one'), http.post('/two')]);

    expect(reloadSession).toHaveBeenCalledTimes(1);
    expect(calls).toEqual(['/one', '/two']);
  });

  it('adds the in-memory CSRF token only to state-changing requests', async () => {
    configureHttp(adapter());
    const seen: Array<{ method?: string; csrf?: string; authorization?: unknown }> = [];
    http.defaults.adapter = async (config) => {
      seen.push({
        method: config.method,
        csrf: config.headers.get('X-CSRF-Token'),
        authorization: config.headers.get('Authorization'),
      });
      return {
        data: { code: 0, msg: '成功', data: null },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };

    await http.get('/one');
    await http.post('/two', { value: 1 });

    expect(seen[0]).toMatchObject({ method: 'get', csrf: undefined, authorization: undefined });
    expect(seen[1]).toMatchObject({ method: 'post', csrf: 'csrf-token', authorization: undefined });
  });

  it('rejects non-zero R envelopes as ApiError', async () => {
    configureHttp(adapter());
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

  it('rejects a download carrying a business error instead of saving JSON as a file', async () => {
    const clearSession = vi.fn();
    configureHttp(adapter({ clearSession }));
    const message = JSON.stringify({ code: 1103, msg: '权限已过期', traceId: 'download' });
    http.defaults.adapter = async (config) => ({
      data: new Blob([message], { type: 'application/json;charset=utf-8' }),
      status: 200,
      statusText: 'OK',
      headers: { 'content-type': 'application/json' },
      config,
    });

    await expect(http.get('/file', { responseType: 'blob' })).rejects.toMatchObject({
      name: 'ApiError',
      code: 1103,
      traceId: 'download',
    });
    expect(clearSession).toHaveBeenCalledOnce();
  });

  it('rejects malformed JSON blobs before they can be downloaded', async () => {
    http.defaults.adapter = async (config) => ({
      data: new Blob(['not JSON'], { type: 'application/json' }),
      status: 200,
      statusText: 'OK',
      headers: {},
      config,
    });

    await expect(http.get('/file', { responseType: 'blob' })).rejects.toThrow('下载响应无效');
  });

  it('routes 403 responses to the forbidden handler', async () => {
    const onForbidden = vi.fn();
    configureHttp(adapter(), { onForbidden });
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

  it('clears the session without refreshing when the BFF marks it expired', async () => {
    const refresh = vi.fn(async () => undefined);
    const clearSession = vi.fn();
    const onUnauthorized = vi.fn();
    configureHttp(adapter({ refresh, clearSession }), { onUnauthorized });
    http.defaults.adapter = async (config) => {
      throw unauthorized(config, true);
    };

    await expect(http.get('/one')).rejects.toBeDefined();
    expect(refresh).not.toHaveBeenCalled();
    expect(clearSession).toHaveBeenCalledTimes(1);
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('clears the session when refresh fails', async () => {
    const clearSession = vi.fn();
    const onUnauthorized = vi.fn();
    configureHttp(
      adapter({
        refresh: vi.fn(async () => {
          throw new Error('refresh failed');
        }),
        clearSession,
      }),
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
