import { createPinia } from 'pinia';
import { createApp } from 'vue';
import App from './App.vue';
import { getNavigation } from '@/api/menu';
import { configureHttp } from '@/api/http';
import { vPerm } from '@/directives/permission';
import { toast } from '@/composables/useToast';
import router, { setNavigationLoader } from '@/router';
import { useAppearanceStore } from '@/stores/appearance';
import { useAuthStore } from '@/stores/auth';
import '@fontsource/ibm-plex-sans/latin-400.css';
import '@fontsource/ibm-plex-sans/latin-500.css';
import '@fontsource/ibm-plex-sans/latin-600.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import '@fontsource/ibm-plex-mono/latin-500.css';
import '@/styles/index.scss';

const pinia = createPinia();
const app = createApp(App);

app.use(pinia);
app.directive('perm', vPerm);
setNavigationLoader(
  import.meta.env.DEV && import.meta.env.VITE_USE_DEMO_NAVIGATION === 'true'
    ? async () => (await import('@/router/demoNavigation')).loadDemoNavigation()
    : getNavigation,
);
const authStore = useAuthStore(pinia);
configureHttp(
  {
    getCsrfToken: () => authStore.csrfToken,
    reloadSession: () => authStore.reloadSession(),
    refresh: () => authStore.refresh(),
    clearSession: () => authStore.clearSession(),
  },
  {
    onUnauthorized: () => {
      const current = router.currentRoute.value;
      if (current.name !== 'login') {
        void router.replace({
          name: 'login',
          query: { redirect: current.fullPath, reason: 'expired' },
        });
      }
    },
    onForbidden: (message) => toast(message, { type: 'error' }),
  },
);
useAppearanceStore(pinia).initAppearance();
app.use(router);
app.mount('#app');
