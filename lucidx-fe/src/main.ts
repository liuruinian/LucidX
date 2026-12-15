import { createPinia } from 'pinia';
import { createApp } from 'vue';
import App from './App.vue';
import { getNavigation } from '@/api/resource';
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
app.use(router);
app.directive('perm', vPerm);
setNavigationLoader(getNavigation);
const authStore = useAuthStore(pinia);
configureHttp(
  {
    getAccessToken: () => authStore.accessToken,
    getRefreshToken: () => authStore.refreshToken,
    refresh: () => authStore.refresh(),
    clearSession: () => authStore.clearSession(),
  },
  {
    onUnauthorized: () => {
      const current = router.currentRoute.value;
      if (current.name !== 'login') {
        void router.replace({ name: 'login', query: { redirect: current.fullPath } });
      }
    },
    onForbidden: (message) => toast(message, { type: 'error' }),
  },
);
useAppearanceStore(pinia).initAppearance();
app.mount('#app');
