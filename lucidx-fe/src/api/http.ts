import axios, { type AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';

interface REnvelope<T = unknown> {
  code: number;
  msg: string;
  data?: T;
  traceId?: string;
  success?: boolean;
}

interface RetryRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

export interface HttpAuthAdapter {
  getCsrfToken: () => string;
  reloadSession: () => Promise<void>;
  refresh: () => Promise<void>;
  clearSession: () => void;
}

export interface HttpHandlers {
  onUnauthorized?: () => void;
  onForbidden?: (message: string) => void;
}

export class ApiError extends Error {
  constructor(
    public readonly code: number,
    message: string,
    public readonly status?: number,
    public readonly traceId?: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

const baseURL = import.meta.env.VITE_API_BASE_URL || '/bff/api';
let reloadPromise: Promise<void> | null = null;
let refreshPromise: Promise<void> | null = null;
let authAdapter: HttpAuthAdapter | null = null;
let handlers: HttpHandlers = {};

export const http = axios.create({
  baseURL,
  timeout: 15_000,
  withCredentials: true,
});

export function configureHttp(auth: HttpAuthAdapter, callbacks: HttpHandlers = {}) {
  authAdapter = auth;
  handlers = callbacks;
}

export function resetHttpStateForTests() {
  reloadPromise = null;
  refreshPromise = null;
  authAdapter = null;
  handlers = {};
}

function isEnvelope(value: unknown): value is REnvelope {
  return (
    typeof value === 'object' &&
    value !== null &&
    'code' in value &&
    typeof (value as REnvelope).code === 'number' &&
    'msg' in value
  );
}

async function decodeDownloadError(response: AxiosResponse): Promise<unknown> {
  const body: unknown = response.data;
  if (response.config.responseType !== 'blob' || !(body instanceof Blob)) {
    return body;
  }

  const contentType = String(response.headers['content-type'] || body.type);
  if (!/^application\/(?:[\w.-]+\+)?json(?:;|$)/i.test(contentType)) {
    return body;
  }

  // 业务失败可能使用 HTTP 200。仅解析有界 JSON，绝不把附件整体解码为字符串。
  if (body.size <= 256 * 1024) {
    try {
      const text = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = () => reject(reader.error);
        reader.readAsText(body);
      });
      const envelope: unknown = JSON.parse(text);
      if (isEnvelope(envelope) && envelope.code !== 0) {
        return envelope;
      }
    } catch (cause) {
      throw new Error('下载响应无效', { cause });
    }
  }
  throw new Error('下载响应无效');
}

function isUnsafe(method?: string) {
  return ['post', 'put', 'patch', 'delete'].includes(method?.toLowerCase() ?? '');
}

function expireSession() {
  authAdapter?.clearSession();
  handlers.onUnauthorized?.();
}

function rejectEnvelope(body: REnvelope, status?: number): Promise<never> {
  if (body.code === 1102 || body.code === 1103) expireSession();
  if (body.code === 403) handlers.onForbidden?.(body.msg || '无访问权限');
  return Promise.reject(new ApiError(body.code, body.msg || '请求失败', status, body.traceId));
}

async function handle401(config: RetryRequestConfig | undefined, cause: unknown) {
  if (!config || config._retry || !authAdapter) {
    expireSession();
    throw cause;
  }

  if (!refreshPromise) {
    refreshPromise = authAdapter
      .refresh()
      .catch((error) => {
        expireSession();
        throw error;
      })
      .finally(() => {
        refreshPromise = null;
      });
  }

  await refreshPromise;
  config._retry = true;
  config.headers.delete('Authorization');
  return http(config);
}

http.interceptors.request.use((config) => {
  const csrfToken = authAdapter?.getCsrfToken();
  if (csrfToken && isUnsafe(config.method)) {
    config.headers.set('X-CSRF-Token', csrfToken);
  }
  return config;
});

async function synchronizeRotation(response?: AxiosResponse) {
  if (!authAdapter || response?.headers['x-lx-session-rotated'] !== 'true') {
    return;
  }

  if (!reloadPromise) {
    reloadPromise = authAdapter.reloadSession().finally(() => {
      reloadPromise = null;
    });
  }
  await reloadPromise;
}

http.interceptors.response.use(
  async (response: AxiosResponse) => {
    await synchronizeRotation(response);
    if (response.config.responseType === 'blob') {
      response.data = await decodeDownloadError(response);
    }
    if (isEnvelope(response.data)) {
      if (response.data.code === 0) {
        return response.data.data;
      }
      if (response.data.code === 401) {
        expireSession();
      }
      return rejectEnvelope(response.data, response.status);
    }
    return response.data;
  },
  async (error: AxiosError) => {
    await synchronizeRotation(error.response);
    if (error.response?.status === 401) {
      const sessionExpired =
        String(error.response.headers['x-lx-session-expired'] ?? '').toLowerCase() === 'true';
      if (sessionExpired) {
        expireSession();
        return Promise.reject(error);
      }
      return handle401(error.config as RetryRequestConfig, error);
    }
    const body = error.response ? await decodeDownloadError(error.response) : undefined;
    if (error.response?.status === 403 && (!isEnvelope(body) || body.code !== 403)) {
      handlers.onForbidden?.(isEnvelope(body) ? body.msg : '无访问权限');
    }
    if (isEnvelope(body)) {
      return rejectEnvelope(body, error.response?.status);
    }
    return Promise.reject(error);
  },
);
