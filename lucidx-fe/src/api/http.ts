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
  getAccessToken: () => string;
  getRefreshToken: () => string;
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

const baseURL = import.meta.env.VITE_API_BASE_URL || (import.meta.env.DEV ? '/api' : '');
let refreshPromise: Promise<void> | null = null;
let authAdapter: HttpAuthAdapter | null = null;
let handlers: HttpHandlers = {};

export const http = axios.create({
  baseURL,
  timeout: 15_000,
});

export function configureHttp(auth: HttpAuthAdapter, callbacks: HttpHandlers = {}) {
  authAdapter = auth;
  handlers = callbacks;
}

export function resetHttpStateForTests() {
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
  if (!config || config._retry || config.url?.includes('/oauth2/')) throw cause;

  const refreshToken = authAdapter?.getRefreshToken();
  if (!authAdapter || !refreshToken) {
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
  config.headers.set('Authorization', `Bearer ${authAdapter.getAccessToken()}`);
  return http(config);
}

http.interceptors.request.use((config) => {
  const token = authAdapter?.getAccessToken();
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

http.interceptors.response.use(
  (response: AxiosResponse) => {
    if (isEnvelope(response.data)) {
      if (response.data.code === 0) return response.data.data;
      if (response.data.code === 401) expireSession();
      return rejectEnvelope(response.data, response.status);
    }
    return response.data;
  },
  (error: AxiosError) => {
    if (error.response?.status === 401) return handle401(error.config as RetryRequestConfig, error);
    if (error.response?.status === 403) {
      const message = (error.response.data as { msg?: string } | undefined)?.msg;
      handlers.onForbidden?.(message || '无访问权限');
    }
    if (isEnvelope(error.response?.data)) {
      return rejectEnvelope(error.response.data, error.response.status);
    }
    return Promise.reject(error);
  },
);
