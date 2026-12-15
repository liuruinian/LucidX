import { fileURLToPath, URL } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 3000,
    proxy: {
      // 开发态只连唯一入口网关；不要直接代理到 system/auth，否则绕开鉴权与限流
      '/api': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/oauth2': { target: 'http://127.0.0.1:8080', changeOrigin: true },
      '/system': { target: 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
  },
});
