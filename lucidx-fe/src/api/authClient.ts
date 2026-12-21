import axios, { type AxiosError } from 'axios';

export class BffApiError extends Error {
  constructor(
    public readonly code: number,
    message: string,
    public readonly status?: number,
    public readonly retryAfter?: number,
    public readonly sessionExpired = false,
  ) {
    super(message);
    this.name = 'BffApiError';
  }
}

const baseURL = import.meta.env.VITE_BFF_BASE_URL || '/bff';

export const authClient = axios.create({
  baseURL,
  timeout: 10_000,
  withCredentials: true,
});

function responseMessage(body: unknown, status?: number): string {
  if (body && typeof body === 'object' && 'msg' in body) {
    const message = (body as { msg?: unknown }).msg;
    if (typeof message === 'string' && message.trim()) return message;
  }
  if (status === 401) return '登录状态已失效，请重新登录';
  if (status === 429) return '尝试过于频繁，请稍后重试';
  if (status && status >= 500) return '登录服务暂不可用，请稍后重试';
  return '请求失败，请稍后重试';
}

authClient.interceptors.response.use(
  (response) => {
    const body = response.data;
    if (body && typeof body === 'object' && 'code' in body) {
      const envelope = body as { code?: unknown; msg?: unknown };
      if (envelope.code === 0) return body.data;
      return Promise.reject(
        new BffApiError(
          typeof envelope.code === 'number' ? envelope.code : 0,
          responseMessage(body, response.status),
          response.status,
        ),
      );
    }
    return body;
  },
  (error: AxiosError) => {
    const response = error.response;
    if (!response) {
      return Promise.reject(new BffApiError(0, '网络连接失败，请检查网络后重试'));
    }
    const retryAfterValue = response.headers['retry-after'];
    const parsedRetryAfter = Number.parseInt(String(retryAfterValue ?? ''), 10);
    const sessionExpired =
      String(response.headers['x-lx-session-expired'] ?? '').toLowerCase() === 'true';
    return Promise.reject(
      new BffApiError(
        response.status,
        responseMessage(response.data, response.status),
        response.status,
        Number.isFinite(parsedRetryAfter) ? parsedRetryAfter : undefined,
        sessionExpired,
      ),
    );
  },
);
