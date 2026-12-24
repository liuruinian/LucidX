<script lang="ts" setup>
import { computed, ref, watch } from 'vue';
import { getNotificationPreferences, saveNotificationPreferences } from '@/api/saas';
import LxButton from '@/components/ui/LxButton.vue';
import LxDialog from '@/components/ui/LxDialog.vue';
import LxSwitch from '@/components/ui/LxSwitch.vue';
import { toast } from '@/composables/useToast';
import type { NotificationPreference } from '@/types/saas';

const props = defineProps<{ types: string[] }>();
const open = defineModel<boolean>('open', { default: false });
const CHANNELS = ['IN_APP', 'SMTP', 'WEBHOOK'] as const;
const CHANNEL_LABELS = { IN_APP: '站内信', SMTP: '邮件', WEBHOOK: 'Webhook' } as const;
const preferences = ref<NotificationPreference[]>([]);
const draft = ref<NotificationPreference[]>([]);
const loading = ref(false);
const saving = ref(false);
const error = ref('');
const types = computed(() =>
  [
    ...new Set([
      ...props.types,
      ...preferences.value.map((item) => item.notificationType),
      'SYSTEM',
    ]),
  ]
    .filter(Boolean)
    .sort(),
);

watch(open, (value) => {
  if (value) void load();
});

async function load() {
  loading.value = true;
  error.value = '';
  try {
    preferences.value = await getNotificationPreferences();
    draft.value = types.value.flatMap((notificationType) =>
      CHANNELS.map((channel) => ({
        channel,
        notificationType,
        enabled:
          preferences.value.find(
            (item) => item.channel === channel && item.notificationType === notificationType,
          )?.enabled ?? true,
      })),
    );
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '通知偏好读取失败，请重试';
  } finally {
    loading.value = false;
  }
}

function preference(channel: NotificationPreference['channel'], notificationType: string) {
  return draft.value.find(
    (item) => item.channel === channel && item.notificationType === notificationType,
  );
}

function updatePreference(
  channel: NotificationPreference['channel'],
  notificationType: string,
  enabled: boolean,
) {
  const target = preference(channel, notificationType);
  if (target) target.enabled = enabled;
}

async function save() {
  if (saving.value || loading.value || error.value || !draft.value.length) return;
  saving.value = true;
  error.value = '';
  try {
    await saveNotificationPreferences(draft.value);
    toast('通知偏好已保存', { type: 'success' });
    open.value = false;
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '通知偏好保存失败，请重试';
  } finally {
    saving.value = false;
  }
}

defineOptions({ name: 'NotificationPreferencesDialog' });
</script>

<template>
  <LxDialog
    v-model:open="open"
    description="按通知类型选择站内信、邮件和 Webhook 渠道。未单独设置时默认启用。"
    :dismissible="!saving"
    title="通知偏好"
    width="640px"
  >
    <p v-if="error" class="preference-error" role="alert">
      {{ error }}
      <LxButton size="sm" variant="secondary" @click="load">重试</LxButton>
    </p>
    <p v-else-if="loading" role="status">正在读取通知偏好…</p>
    <div v-else class="preference-list">
      <section
        v-for="type in types"
        :key="type"
        :aria-label="`${type} 通知偏好`"
        class="preference-group"
      >
        <h3>{{ type }}</h3>
        <div v-for="channel in CHANNELS" :key="channel" class="preference-row">
          <span>{{ CHANNEL_LABELS[channel] }}</span>
          <LxSwitch
            :label="`${CHANNEL_LABELS[channel]} · ${type} 通知`"
            :model-value="preference(channel, type)?.enabled ?? true"
            :disabled="saving"
            @update:model-value="updatePreference(channel, type, $event)"
          />
        </div>
      </section>
    </div>
    <template #footer>
      <LxButton :disabled="saving" variant="ghost" @click="open = false">取消</LxButton>
      <LxButton
        :disabled="loading || !!error || !draft.length"
        :loading="saving"
        variant="primary"
        @click="save"
        >保存</LxButton
      >
    </template>
  </LxDialog>
</template>

<style lang="scss" scoped>
.preference-list {
  display: grid;
  gap: var(--c-s5);
}

.preference-group {
  display: grid;
  gap: var(--c-s2);

  h3 {
    margin: 0;
    color: var(--c-ink-900);
    font-family: var(--c-font-mono);
    font-size: var(--c-text-md);
  }
}

.preference-row {
  display: flex;
  min-height: var(--c-h-control);
  padding: var(--c-s2) 0;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s4);
  border-bottom: 1px solid var(--c-line);
  color: var(--c-ink-700);
}

.preference-error {
  display: flex;
  margin: 0;
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s3);
  color: var(--c-danger-fg);
}

@media (max-width: 480px) {
  .preference-row {
    align-items: flex-start;
  }
}
</style>
