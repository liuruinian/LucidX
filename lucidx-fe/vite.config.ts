import { availableParallelism } from 'node:os';
import { fileURLToPath, URL } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [vue()],
  cacheDir: process.env.LUCIDX_E2E === '1' ? 'node_modules/.vite-e2e' : undefined,
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 3000,
    allowedHosts: ['host.docker.internal'],
    headers: {
      'Content-Security-Policy':
        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'",
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
      'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
      'Cross-Origin-Opener-Policy': 'same-origin',
      'Cross-Origin-Embedder-Policy': 'require-corp',
      'Cross-Origin-Resource-Policy': 'same-origin',
    },
    proxy: {
      // 开发态通过同源代理访问 BFF，浏览器只持有 HttpOnly 会话 Cookie。
      '/bff': {
        target: `http://127.0.0.1:${Number(process.env.LUCIDX_BFF_PORT || 8083)}`,
        changeOrigin: true,
      },
      '/openapi': {
        target: `http://127.0.0.1:${Number(process.env.LUCIDX_SYSTEM_PORT || 8082)}`,
        changeOrigin: true,
      },
      '/ai-public': {
        target: `http://127.0.0.1:${Number(process.env.LUCIDX_GATEWAY_PORT || 8080)}`,
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    // 限制同时创建的 jsdom 环境，保留测试隔离并避免高并发冷加载超时。
    maxWorkers: Math.max(1, Math.min(4, availableParallelism())),
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
  },
});
