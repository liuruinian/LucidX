import axios from 'axios';

const baseURL = import.meta.env.VITE_API_BASE_URL || (import.meta.env.DEV ? '/api' : '');
const clientId = import.meta.env.VITE_AUTH_CLIENT_ID || 'lucidx-web';
const clientSecret = import.meta.env.VITE_AUTH_CLIENT_SECRET ?? '';

export const authClient = axios.create({
  baseURL,
  timeout: 10_000,
});

authClient.interceptors.request.use((config) => {
  if (!config.headers.Authorization && config.url?.startsWith('/oauth2/')) {
    if (!clientSecret) {
      return Promise.reject(new Error('尚未配置 VITE_AUTH_CLIENT_SECRET，无法调用授权端点'));
    }
    config.headers.Authorization = `Basic ${btoa(`${clientId}:${clientSecret}`)}`;
  }
  return config;
});
