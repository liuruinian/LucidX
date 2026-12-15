<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxIcon from '@/components/ui/LxIcon.vue';
import type { OpenApiRoute } from '@/types/apikey';

const props = withDefaults(
  defineProps<{
    appKey?: string;
    customerName?: string;
    routes: OpenApiRoute[];
    authorizedIds: string[];
    saving?: boolean;
  }>(),
  { appKey: '', customerName: '', saving: false },
);

const emit = defineEmits<{ save: [routeIds: string[]] }>();
const open = defineModel<boolean>('open', { default: false });
const selected = ref<string[]>([]);

watch(
  () => open.value,
  (value) => {
    if (value) selected.value = [...props.authorizedIds];
  },
  { immediate: true },
);

const groups = computed(() => {
  const map = new Map<string, OpenApiRoute[]>();
  for (const route of props.routes) {
    const key = route.module?.trim() || '未分组';
    const list = map.get(key) ?? [];
    list.push(route);
    map.set(key, list);
  }
  return [...map.entries()].map(([module, routes]) => ({ module, routes }));
});

function toggle(id: string) {
  selected.value = selected.value.includes(id)
    ? selected.value.filter((item) => item !== id)
    : [...selected.value, id];
}

function selectAll() {
  selected.value = props.routes.map((route) => route.id);
}

function clearAll() {
  selected.value = [];
}

function toggleGroup(routes: OpenApiRoute[]) {
  const ids = routes.map((route) => route.id);
  const allSelectedInGroup = ids.every((id) => selected.value.includes(id));
  if (allSelectedInGroup) {
    selected.value = selected.value.filter((id) => !ids.includes(id));
  } else {
    selected.value = [...new Set([...selected.value, ...ids])];
  }
}

function groupSelected(routes: OpenApiRoute[]) {
  return routes.length > 0 && routes.every((route) => selected.value.includes(route.id));
}

function save() {
  emit(
    'save',
    props.routes.filter((route) => selected.value.includes(route.id)).map((route) => route.id),
  );
}

defineOptions({ name: 'ApiKeyAuthorizeDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    title="API 授权"
    :description="`为 ${customerName || '当前客户'} 配置可调用的接口；未勾选接口将由 APISIX 直接返回 403。`"
    width="760px"
    :dismissible="!saving"
  >
    <div class="auth">
      <div class="auth__summary">
        <div>
          <span class="auth__label">AppKey</span>
          <code>{{ appKey || '—' }}</code>
        </div>
        <div class="auth__actions">
          <LxButton size="sm" variant="secondary" @click="selectAll">全选</LxButton>
          <LxButton size="sm" variant="ghost" @click="clearAll">清空</LxButton>
        </div>
      </div>
      <p class="auth__selected">已选择 {{ selected.length }} / {{ routes.length }} 条路由</p>

      <div v-if="routes.length" class="auth__groups">
        <section v-for="group in groups" :key="group.module" class="auth-group">
          <header class="auth-group__header">
            <button
              type="button"
              class="auth-group__toggle"
              :aria-pressed="groupSelected(group.routes)"
              @click="toggleGroup(group.routes)"
            >
              <span
                class="auth-check"
                :data-checked="groupSelected(group.routes)"
                aria-hidden="true"
              >
                <LxIcon v-if="groupSelected(group.routes)" name="check" :size="12" />
              </span>
              <strong>{{ group.module }}</strong>
              <span>{{ group.routes.length }} 个接口</span>
            </button>
          </header>
          <div class="auth-group__list">
            <label
              v-for="route in group.routes"
              :key="route.id"
              class="auth-route"
              :class="{ 'is-checked': selected.includes(route.id) }"
            >
              <input
                type="checkbox"
                :checked="selected.includes(route.id)"
                :aria-label="`授权 ${route.routeName}`"
                @change="toggle(route.id)"
              />
              <span
                class="auth-check"
                :data-checked="selected.includes(route.id)"
                aria-hidden="true"
              >
                <LxIcon v-if="selected.includes(route.id)" name="check" :size="12" />
              </span>
              <span class="auth-route__main">
                <strong>{{ route.routeName }}</strong>
                <small>{{ route.routeKey }} · {{ route.httpMethod }} {{ route.uri }}</small>
              </span>
              <span v-if="!route.aclEnabled" class="auth-route__warn"
                >ACL 未启用，将同步为停用</span
              >
            </label>
          </div>
        </section>
      </div>
      <div v-else class="auth__empty">
        <LxIcon name="link" :size="26" />
        <p>还没有启用的 API 路由，请先到“API 路由”页签创建并同步。</p>
      </div>

      <p class="auth__note">
        保存后会立即更新数据库授权关系并同步消费者标签。未授权或未绑定的 AppKey
        调用对应接口时，APISIX 将直接返回 403。
      </p>
    </div>
    <template #footer>
      <LxButton variant="ghost" :disabled="saving" @click="open = false">取消</LxButton>
      <LxButton variant="primary" :loading="saving" @click="save">保存授权</LxButton>
    </template>
  </LxDialog>
</template>

<style scoped lang="scss">
.auth {
  display: grid;
  gap: var(--c-s3);
}

.auth__summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s4);
  padding: var(--c-s3) var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-sunken);
}

.auth__label {
  display: block;
  margin-bottom: 4px;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.auth__summary code {
  font-family: var(--c-font-mono);
  font-size: var(--c-text-md);
  color: var(--c-ink-900);
}

.auth__actions {
  display: flex;
  gap: var(--c-s2);
}

.auth__selected {
  margin: 0;
  color: var(--c-ink-600);
  font-size: var(--c-text-sm);
}

.auth__groups {
  display: grid;
  max-height: 48vh;
  gap: var(--c-s3);
  overflow-y: auto;
  padding-right: 2px;
}

.auth-group {
  overflow: hidden;
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);
  background: var(--c-paper);
}

.auth-group__header {
  border-bottom: 1px solid var(--c-line);
  background: var(--c-sunken);
}

.auth-group__toggle {
  display: flex;
  width: 100%;
  padding: var(--c-s2) var(--c-s3);
  align-items: center;
  gap: var(--c-s2);
  border: 0;
  background: transparent;
  color: var(--c-ink-900);
  font-size: var(--c-text-md);
  text-align: left;
  cursor: pointer;

  span:last-child {
    margin-left: auto;
    color: var(--c-ink-500);
    font-size: var(--c-text-sm);
  }
}

.auth-group__list {
  display: grid;
}

.auth-route {
  display: flex;
  padding: var(--c-s3);
  align-items: center;
  gap: var(--c-s3);
  border-bottom: 1px solid var(--c-line);
  cursor: pointer;

  &:last-child {
    border-bottom: 0;
  }

  input {
    position: absolute;
    opacity: 0;
    pointer-events: none;
  }

  &.is-checked,
  &:hover {
    background: var(--c-hover);
  }
}

.auth-check {
  display: inline-grid;
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  place-items: center;
  border: 1px solid var(--c-line-strong);
  border-radius: 4px;
  background: var(--c-paper);
  color: var(--c-on-primary);

  &[data-checked='true'] {
    border-color: var(--c-brand-600);
    background: var(--c-brand-600);
  }
}

.auth-route__main {
  display: grid;
  min-width: 0;
  flex: 1;
  gap: 2px;

  strong {
    color: var(--c-ink-900);
    font-size: var(--c-text-md);
    font-weight: 500;
  }

  small {
    overflow: hidden;
    color: var(--c-ink-500);
    font-family: var(--c-font-mono);
    font-size: 12px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.auth-route__warn {
  color: var(--c-warning-fg);
  font-size: var(--c-text-sm);
}

.auth__empty {
  display: grid;
  padding: var(--c-s8) var(--c-s4);
  place-items: center;
  gap: var(--c-s3);
  border: 1px dashed var(--c-line-strong);
  border-radius: var(--c-r-md);
  color: var(--c-ink-500);
  text-align: center;

  p {
    margin: 0;
    font-size: var(--c-text-md);
  }
}

.auth__note {
  margin: 0;
  padding: var(--c-s3);
  border-radius: var(--c-r-sm);
  background: var(--c-warning-bg);
  color: var(--c-warning-fg);
  font-size: var(--c-text-sm);
  line-height: 1.6;
}
</style>
